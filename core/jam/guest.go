package jam

import (
	"context"
	"fmt"
	"log/slog"
	"slices"
	"sync"
	"sync/atomic"
	"time"

	"github.com/letsmoe/drift/core/music"
	"github.com/letsmoe/drift/core/queue"
)

const unreachableMessage = "Could not reach the jam. Are you on the same Wi-Fi?"

// guestSession is the user in somebody else's jam: a remote that shows the
// host's queue and sends the user's adds, and keeps both across dropped
// connections.
type guestSession struct {
	jam       *Jam
	transport Transport
	endpoint  string
	secret    string
	name      string
	deviceID  string
	timing    timing
	logger    *slog.Logger
	ctx       context.Context
	cancel    context.CancelFunc

	mutex    sync.Mutex
	status   Status
	failure  string
	token    string
	memberID string
	session  string
	members  []Member
	queue    *queue.State
	version  uint64
	origin   string
	playback *Playback
	pending  []PendingAdd
	sent     int
	// outgoing is the live connection, nil between connections.
	outgoing *sender
	// joined is true once the host let the guest in at least once.
	joined bool
	// connection ends with the live connection; the clock sync loops run in it.
	connection context.Context

	estimator *ClockEstimator
	pingCount atomic.Uint64
	pongs     chan pongArrival
	// clockWake makes the clock loop measure at once, e.g. when the party speaker turns on.
	clockWake chan struct{}
	// audio is what the host said it plays for a video.
	audio map[string]AudioIdentity
}

func newGuest(jam *Jam, endpoint, secret, name string) *guestSession {
	ctx, cancel := context.WithCancel(context.Background())
	return &guestSession{
		jam:       jam,
		transport: jam.config.transport,
		endpoint:  endpoint,
		secret:    secret,
		name:      name,
		deviceID:  jam.deviceID,
		timing:    jam.config.timing,
		logger:    jam.config.logger,
		ctx:       ctx,
		cancel:    cancel,
		status:    StatusConnecting,
		estimator: NewClockEstimator(),
		pongs:     make(chan pongArrival, 32),
		clockWake: make(chan struct{}, 1),
		audio:     map[string]AudioIdentity{},
	}
}

// run connects, and connects again after every loss, until the jam ends.
func (guest *guestSession) run() {
	failures := 0
	delay := guest.timing.reconnectDelay
	for guest.ctx.Err() == nil {
		reached := guest.connectOnce()
		if guest.ctx.Err() != nil {
			return
		}
		if reached {
			failures = 0
			delay = guest.timing.reconnectDelay
		} else {
			failures++
		}
		if guest.giveUp(failures) {
			return
		}
		guest.markReconnecting()
		guest.wait(delay)
		delay = min(delay*2, guest.timing.maxReconnect)
	}
}

// giveUp ends a first join that never reached the host; a guest that was in
// keeps trying.
func (guest *guestSession) giveUp(failures int) bool {
	guest.mutex.Lock()
	if guest.joined || failures < guest.timing.connectAttempts {
		guest.mutex.Unlock()
		return false
	}
	guest.status = StatusFailed
	guest.failure = unreachableMessage
	guest.mutex.Unlock()
	guest.cancel()
	guest.jam.notify()
	return true
}

func (guest *guestSession) markReconnecting() {
	guest.mutex.Lock()
	if guest.joined {
		guest.status = StatusReconnecting
	}
	guest.mutex.Unlock()
	guest.jam.notify()
}

func (guest *guestSession) wait(delay time.Duration) {
	timer := time.NewTimer(delay)
	defer timer.Stop()
	select {
	case <-timer.C:
	case <-guest.ctx.Done():
	}
}

// connectOnce runs one connection and reports whether the host answered.
func (guest *guestSession) connectOnce() bool {
	dialing, cancel := context.WithTimeout(guest.ctx, guest.timing.dialTimeout)
	link, err := guest.transport.Dial(dialing, guest.endpoint)
	cancel()
	if err != nil {
		guest.logger.Debug("jam: dial", "error", err)
		return false
	}
	outgoing := newSender(link, guest.jam.config.clock)
	defer outgoing.finish()
	connection, endConnection := context.WithCancel(guest.ctx)
	defer endConnection()
	guest.setOutgoing(outgoing, connection)
	defer guest.setOutgoing(nil, nil)
	outgoing.send(guest.helloMessage())
	return guest.readMessages(link)
}

func (guest *guestSession) helloMessage() wireMessage {
	guest.mutex.Lock()
	defer guest.mutex.Unlock()
	return wireMessage{
		Type:     wireHello,
		Protocol: protocolVersion,
		Name:     guest.name,
		DeviceID: guest.deviceID,
		Secret:   guest.secret,
		Token:    guest.token,
	}
}

func (guest *guestSession) setOutgoing(outgoing *sender, connection context.Context) {
	guest.mutex.Lock()
	guest.outgoing = outgoing
	guest.connection = connection
	guest.mutex.Unlock()
}

// readMessages applies what the host sends until the link ends, and reports
// whether the host answered at all.
func (guest *guestSession) readMessages(link Link) bool {
	answered := false
	for {
		data, err := link.Receive()
		receivedAt := guest.jam.config.clock()
		if err != nil {
			return answered
		}
		message, ok := decodeWire(data)
		if !ok {
			continue
		}
		answered = true
		if guest.apply(message, receivedAt) {
			_ = link.Close()
			return answered
		}
	}
}

// apply handles one message and reports whether the jam is over for this guest.
func (guest *guestSession) apply(message wireMessage, receivedAt time.Duration) bool {
	switch message.Type {
	case wireClockPong:
		guest.receivePong(message, receivedAt)
		return false
	case wireParty:
		guest.receiveParty(message.Party)
	case wireTick:
		guest.receiveTick(message.Tick)
	case wireWaiting:
		guest.setStatus(StatusAwaiting)
	case wireWelcome:
		guest.welcomed(message)
	case wireRoster:
		guest.setMembers(message.Members)
	case wireQueue:
		guest.receiveQueue(message)
	case wirePlayback:
		guest.setPlayback(message.Playback)
	case wireAck:
		guest.acknowledge(message.Acks)
	case wireDeclined:
		return guest.end(StatusDeclined, "")
	case wireRejected:
		return guest.end(StatusFailed, message.Reason)
	case wireBye:
		return guest.end(StatusClosed, "")
	}
	guest.jam.notify()
	return false
}

func (guest *guestSession) setStatus(status Status) {
	guest.mutex.Lock()
	guest.status = status
	guest.mutex.Unlock()
}

func (guest *guestSession) setMembers(members []Member) {
	guest.mutex.Lock()
	guest.members = members
	guest.mutex.Unlock()
}

func (guest *guestSession) setPlayback(playback *Playback) {
	guest.mutex.Lock()
	guest.playback = playback
	guest.mutex.Unlock()
}

// end finishes the jam for this guest, for good.
func (guest *guestSession) end(status Status, reason string) bool {
	guest.mutex.Lock()
	guest.status = status
	guest.failure = reason
	guest.mutex.Unlock()
	guest.jam.party.reset()
	guest.cancel()
	guest.jam.notify()
	return true
}

// welcomed takes the session the host describes and sends the adds that were
// waiting for a connection.
func (guest *guestSession) welcomed(message wireMessage) {
	guest.mutex.Lock()
	newSession := message.Session != guest.session
	if newSession {
		guest.queue = nil
		guest.version = 0
		guest.origin = ""
		guest.session = message.Session
		guest.audio = map[string]AudioIdentity{}
	}
	guest.token = message.Token
	guest.memberID = message.MemberID
	guest.members = message.Members
	guest.playback = message.Playback
	guest.status = StatusConnected
	guest.joined = true
	guest.adoptQueueLocked(message)
	guest.dropAcknowledgedLocked(message.Acks)
	resend := slices.Clone(guest.pending)
	outgoing := guest.outgoing
	guest.mutex.Unlock()
	if newSession {
		guest.estimator.Forget()
		guest.jam.party.reset()
	}
	guest.receiveParty(message.Party)
	guest.startClockSync()
	for _, pending := range resend {
		outgoing.send(addMessage(pending))
	}
}

func addMessage(pending PendingAdd) wireMessage {
	track := pending.Track
	return wireMessage{Type: wireAdd, RequestID: pending.RequestID, Track: &track}
}

func (guest *guestSession) receiveQueue(message wireMessage) {
	guest.mutex.Lock()
	guest.adoptQueueLocked(message)
	guest.dropAcknowledgedLocked(message.Acks)
	guest.mutex.Unlock()
}

// adoptQueueLocked keeps the newest queue; acks apply either way.
func (guest *guestSession) adoptQueueLocked(message wireMessage) {
	if message.Queue == nil {
		return
	}
	if guest.queue != nil && !isNewer(message.Version, message.Origin, guest.version, guest.origin) {
		return
	}
	guest.queue = message.Queue
	guest.version = message.Version
	guest.origin = message.Origin
}

func (guest *guestSession) acknowledge(requestIDs []string) {
	guest.mutex.Lock()
	guest.dropAcknowledgedLocked(requestIDs)
	guest.mutex.Unlock()
}

func (guest *guestSession) dropAcknowledgedLocked(requestIDs []string) {
	if len(requestIDs) == 0 {
		return
	}
	guest.pending = slices.DeleteFunc(guest.pending, func(pending PendingAdd) bool {
		return slices.Contains(requestIDs, pending.RequestID)
	})
}

// add keeps the tracks as pending and sends them when there is a connection
// the host let the guest in on; otherwise the welcome after the next
// reconnect sends them.
func (guest *guestSession) add(tracks []music.Track) error {
	guest.mutex.Lock()
	if guest.ctx.Err() != nil {
		guest.mutex.Unlock()
		return ErrSessionOver
	}
	added := make([]PendingAdd, len(tracks))
	for position, track := range tracks {
		guest.sent++
		requestID := fmt.Sprintf("%s-%d", guest.deviceID, guest.sent)
		added[position] = PendingAdd{RequestID: requestID, Track: track}
	}
	guest.pending = append(guest.pending, added...)
	outgoing := guest.outgoing
	connected := guest.status == StatusConnected
	guest.mutex.Unlock()

	if connected && outgoing != nil {
		for _, pending := range added {
			outgoing.send(addMessage(pending))
		}
	}
	guest.jam.notify()
	return nil
}

// fill writes the guest's view into state.
func (guest *guestSession) fill(state *State) {
	guest.mutex.Lock()
	defer guest.mutex.Unlock()
	state.Role = RoleGuest
	state.Status = guest.status
	state.Error = guest.failure
	state.Self = Member{ID: guest.memberID, Name: guest.name, Online: guest.status == StatusConnected}
	if guest.members != nil {
		state.Members = slices.Clone(guest.members)
	}
	state.Queue = guest.queue
	state.Pending = slices.Clone(guest.pending)
	state.Playback = guest.playback
}

// stop leaves the jam, telling the host when there is a connection.
func (guest *guestSession) stop() {
	guest.mutex.Lock()
	outgoing := guest.outgoing
	guest.mutex.Unlock()
	if outgoing != nil {
		outgoing.send(wireMessage{Type: wireBye})
		outgoing.finish()
	}
	guest.cancel()
}
