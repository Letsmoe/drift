package jam

import (
	"crypto/subtle"
	"log/slog"
	"slices"
	"sync"
	"time"

	"github.com/letsmoe/drift/core/music"
	"github.com/letsmoe/drift/core/queue"
)

const (
	maxGuests = 12
	// More waiting requests than this are turned away, against join floods.
	maxRequests = 8
	// How many handled add requests a member's repeats are checked against.
	handledMemory = 512
)

// member is a guest the host let in. It stays in the session while offline, so
// it can come back with its token and its adds are not applied twice.
type member struct {
	id       string
	name     string
	deviceID string
	token    string
	// sender is nil while the guest is offline.
	sender  *sender
	handled map[string]bool
	// handledOrder remembers the oldest handled request IDs to forget first.
	handledOrder []string
	// unacked are applied adds the guest has not been told about yet.
	unacked []string
	// sync is the guest's last report about the party speaker.
	sync *MemberSync
}

func (guest *member) view() Member {
	return Member{ID: guest.id, Name: guest.name, Online: guest.sender != nil, Sync: guest.sync}
}

// request is a guest the host's owner has to decide about.
type request struct {
	id       string
	name     string
	deviceID string
	sender   *sender
	timer    *time.Timer
}

func (waiting *request) view() Member {
	return Member{ID: waiting.id, Name: waiting.name, Online: true}
}

// hostSession is the jam the user hosts.
type hostSession struct {
	jam             *Jam
	queue           Queue
	listener        Listener
	stopAdvertising func()
	instance        string
	invitation      Invitation
	joinCode        string
	qrText          string
	self            Member
	timing          timing
	logger          *slog.Logger

	mutex    sync.Mutex
	members  []*member
	requests []*request
	// declined are device IDs turned away; they are not asked about again.
	declined      map[string]bool
	version       uint64
	state         queue.State
	fingerprint   string
	playback      *Playback
	failedSecrets int
	party         partyHost
}

func startHost(jam *Jam, name string) (*hostSession, error) {
	address, err := jam.config.localAddress()
	if err != nil {
		return nil, err
	}
	listener, err := jam.config.transport.Listen()
	if err != nil {
		return nil, err
	}
	invitation, err := invitationFor(address, listener.Port(), randomHex(secretBytes))
	if err != nil {
		_ = listener.Close()
		return nil, err
	}
	host := &hostSession{
		jam:        jam,
		queue:      jam.queue,
		listener:   listener,
		instance:   "drift-" + randomHex(4),
		invitation: invitation,
		self:       Member{ID: randomHex(4), Name: name, Host: true, Online: true},
		timing:     jam.config.timing,
		logger:     jam.config.logger,
		declined:   map[string]bool{},
		state:      jam.queue.State(),
	}
	host.fingerprint = fingerprintOf(host.state)
	host.joinCode, err = invitation.Code()
	if err == nil {
		host.qrText, err = invitation.QRText()
	}
	if err != nil {
		_ = listener.Close()
		return nil, err
	}
	host.advertise()
	host.serveAudio()
	jam.party.reset()
	jam.party.useClock(identityClock{})
	go host.acceptLoop()
	return host, nil
}

// advertise announces the jam; a network without multicast still has join codes.
func (host *hostSession) advertise() {
	announcement := Announcement{Instance: host.instance, Port: host.listener.Port(), HostName: host.self.Name}
	stop, err := host.jam.config.discovery.Advertise(announcement)
	if err != nil {
		host.logger.Warn("jam: not announced on the network", "error", err)
		return
	}
	host.stopAdvertising = stop
}

func (host *hostSession) acceptLoop() {
	for {
		link, err := host.listener.Accept()
		if err != nil {
			return
		}
		go host.serve(link)
	}
}

// serve runs one guest connection from its hello to its end.
func (host *hostSession) serve(link Link) {
	outgoing := newSender(link, host.jam.config.clock)
	defer outgoing.finish()
	hello, ok := host.readHello(link)
	if !ok {
		return
	}
	host.admit(outgoing, hello)
	host.readMessages(link, outgoing)
	host.linkClosed(outgoing)
}

func (host *hostSession) readHello(link Link) (wireMessage, bool) {
	timer := time.AfterFunc(host.timing.helloTimeout, func() { _ = link.Close() })
	defer timer.Stop()
	data, err := link.Receive()
	if err != nil {
		return wireMessage{}, false
	}
	hello, ok := decodeWire(data)
	return hello, ok && hello.Type == wireHello
}

// admit decides what a hello gets: back in with its token, in with the secret,
// or onto the list of requests.
func (host *hostSession) admit(outgoing *sender, hello wireMessage) {
	if hello.Protocol != protocolVersion {
		rejectGuest(outgoing, "This jam runs a different version of Drift.")
		return
	}
	if host.admitWithToken(outgoing, hello) || host.admitWithSecret(outgoing, hello) {
		return
	}
	host.queueRequest(outgoing, hello)
}

func rejectGuest(outgoing *sender, reason string) {
	outgoing.send(wireMessage{Type: wireRejected, Reason: reason})
	outgoing.finish()
}

// admitWithToken lets a returning guest back in.
func (host *hostSession) admitWithToken(outgoing *sender, hello wireMessage) bool {
	if hello.Token == "" {
		return false
	}
	host.mutex.Lock()
	returning := host.memberWithTokenLocked(hello.Token)
	if returning == nil {
		host.mutex.Unlock()
		return false
	}
	previous := returning.sender
	host.attachLocked(returning, outgoing)
	host.mutex.Unlock()
	closePrevious(previous)
	host.jam.notify()
	return true
}

func (host *hostSession) memberWithTokenLocked(token string) *member {
	for _, guest := range host.members {
		if subtle.ConstantTimeCompare([]byte(guest.token), []byte(token)) == 1 {
			return guest
		}
	}
	return nil
}

func closePrevious(previous *sender) {
	if previous == nil {
		return
	}
	_ = previous.link.Close()
}

// admitWithSecret lets in a guest that holds the join code.
func (host *hostSession) admitWithSecret(outgoing *sender, hello wireMessage) bool {
	if hello.Secret == "" {
		return false
	}
	host.mutex.Lock()
	reason := host.secretRefusalLocked(hello.Secret)
	if reason != "" {
		host.mutex.Unlock()
		rejectGuest(outgoing, reason)
		return true
	}
	guest := host.newMemberLocked(cleanName(hello.Name), hello.DeviceID)
	host.attachLocked(guest, outgoing)
	host.mutex.Unlock()
	host.jam.notify()
	return true
}

// secretRefusalLocked says why a secret does not get its holder in, or "" when it does.
func (host *hostSession) secretRefusalLocked(secret string) string {
	if host.failedSecrets >= host.timing.maxSecretFailure {
		return "Too many wrong codes. Ask the host to let you in."
	}
	if subtle.ConstantTimeCompare([]byte(secret), []byte(host.invitation.Secret)) != 1 {
		host.failedSecrets++
		return "That code does not match this jam."
	}
	if len(host.members) >= maxGuests {
		return "This jam is full."
	}
	return ""
}

func (host *hostSession) newMemberLocked(name, deviceID string) *member {
	guest := &member{
		id:       randomHex(4),
		name:     name,
		deviceID: deviceID,
		token:    randomHex(16),
		handled:  map[string]bool{},
	}
	host.members = append(host.members, guest)
	return guest
}

// attachLocked connects a member to a sender and brings the guest up to date.
// The welcome goes into the outbox before any later queue message can, so a
// guest never sees a queue change before the session it belongs to.
func (host *hostSession) attachLocked(guest *member, outgoing *sender) {
	guest.sender = outgoing
	outgoing.send(wireMessage{
		Type:     wireWelcome,
		MemberID: guest.id,
		Token:    guest.token,
		Session:  host.instance,
		Members:  host.rosterLocked(),
		Queue:    &host.state,
		Version:  host.version,
		Origin:   host.self.ID,
		Playback: host.playback,
		Acks:     guest.unacked,
		Party:    host.partyInfoLocked(),
	})
	guest.unacked = nil
	host.broadcastRosterLocked()
}

// queueRequest puts a guest without a secret or token on the list of requests.
func (host *hostSession) queueRequest(outgoing *sender, hello wireMessage) {
	host.mutex.Lock()
	if host.declined[hello.DeviceID] && hello.DeviceID != "" {
		host.mutex.Unlock()
		outgoing.send(wireMessage{Type: wireDeclined})
		outgoing.finish()
		return
	}
	if len(host.requests) >= maxRequests || len(host.members) >= maxGuests {
		host.mutex.Unlock()
		rejectGuest(outgoing, "This jam cannot take more guests right now.")
		return
	}
	waiting := &request{id: randomHex(4), name: cleanName(hello.Name), deviceID: hello.DeviceID, sender: outgoing}
	waiting.timer = time.AfterFunc(host.timing.approvalTimeout, func() { host.expireRequest(waiting.id) })
	host.requests = append(host.requests, waiting)
	host.mutex.Unlock()
	outgoing.send(wireMessage{Type: wireWaiting})
	host.jam.notify()
}

func (host *hostSession) expireRequest(requestID string) {
	waiting := host.takeRequest(requestID)
	if waiting == nil {
		return
	}
	rejectGuest(waiting.sender, "The host did not answer in time.")
	host.jam.notify()
}

// takeRequest removes a waiting request from the list.
func (host *hostSession) takeRequest(requestID string) *request {
	host.mutex.Lock()
	defer host.mutex.Unlock()
	index := slices.IndexFunc(host.requests, func(waiting *request) bool { return waiting.id == requestID })
	if index < 0 {
		return nil
	}
	waiting := host.requests[index]
	host.requests = slices.Delete(host.requests, index, index+1)
	waiting.timer.Stop()
	return waiting
}

func (host *hostSession) approve(requestID string) error {
	waiting := host.takeRequest(requestID)
	if waiting == nil {
		return ErrRequestGone
	}
	host.mutex.Lock()
	guest := host.newMemberLocked(waiting.name, waiting.deviceID)
	host.attachLocked(guest, waiting.sender)
	host.mutex.Unlock()
	host.jam.notify()
	return nil
}

func (host *hostSession) decline(requestID string) {
	waiting := host.takeRequest(requestID)
	if waiting == nil {
		return
	}
	host.mutex.Lock()
	if waiting.deviceID != "" {
		host.declined[waiting.deviceID] = true
	}
	host.mutex.Unlock()
	waiting.sender.send(wireMessage{Type: wireDeclined})
	waiting.sender.finish()
	host.jam.notify()
}

// readMessages handles what a guest sends until its link ends.
func (host *hostSession) readMessages(link Link, outgoing *sender) {
	for {
		data, err := link.Receive()
		receivedAt := host.jam.config.clock()
		if err != nil {
			return
		}
		message, ok := decodeWire(data)
		if !ok {
			continue
		}
		if message.Type == wireBye {
			return
		}
		host.handleMessage(outgoing, message, receivedAt)
	}
}

// handleMessage answers what an admitted guest sends; anything else is ignored.
func (host *hostSession) handleMessage(outgoing *sender, message wireMessage, receivedAt time.Duration) {
	if !host.isMember(outgoing) {
		return
	}
	switch message.Type {
	case wireAdd:
		host.handleAdd(outgoing, message)
	case wireClockPing:
		host.answerPing(outgoing, message, receivedAt)
	case wireSyncReport:
		host.recordSync(outgoing, message.Sync)
	case wireTickRequest:
		host.requestTick()
	}
}

// handleAdd queues a guest's track, once per request ID.
func (host *hostSession) handleAdd(outgoing *sender, message wireMessage) {
	if message.RequestID == "" || message.Track == nil || message.Track.VideoID == "" {
		return
	}
	host.mutex.Lock()
	guest := host.memberOfLocked(outgoing)
	if guest == nil {
		host.mutex.Unlock()
		return
	}
	repeat := guest.handled[message.RequestID]
	if !repeat {
		host.rememberHandledLocked(guest, message.RequestID)
	}
	guest.unacked = append(guest.unacked, message.RequestID)
	name := guest.name
	host.mutex.Unlock()

	if !repeat {
		// The queue reports the change through QueueChanged, which carries the ack.
		host.queue.AddFrom([]music.Track{*message.Track}, name)
	}
	host.flushAcks(guest)
}

func (host *hostSession) isMember(outgoing *sender) bool {
	host.mutex.Lock()
	defer host.mutex.Unlock()
	return host.memberOfLocked(outgoing) != nil
}

func (host *hostSession) memberOfLocked(outgoing *sender) *member {
	for _, guest := range host.members {
		if guest.sender == outgoing {
			return guest
		}
	}
	return nil
}

func (host *hostSession) rememberHandledLocked(guest *member, requestID string) {
	guest.handled[requestID] = true
	guest.handledOrder = append(guest.handledOrder, requestID)
	if len(guest.handledOrder) > handledMemory {
		delete(guest.handled, guest.handledOrder[0])
		guest.handledOrder = guest.handledOrder[1:]
	}
}

// flushAcks tells a guest about adds no queue message has acknowledged. A repeated
// add lands here too: the guest asks again because it never heard the answer.
func (host *hostSession) flushAcks(guest *member) {
	host.mutex.Lock()
	defer host.mutex.Unlock()
	if guest.sender == nil {
		return
	}
	acks := guest.unacked
	guest.unacked = nil
	if len(acks) == 0 {
		return
	}
	guest.sender.send(wireMessage{Type: wireAck, Acks: acks})
}

// linkClosed marks the guest of a closed link offline, or drops its request.
func (host *hostSession) linkClosed(outgoing *sender) {
	host.mutex.Lock()
	guest := host.memberOfLocked(outgoing)
	if guest != nil {
		guest.sender = nil
		host.broadcastRosterLocked()
	}
	dropped := host.dropRequestOfLocked(outgoing)
	host.mutex.Unlock()
	if guest != nil || dropped {
		host.jam.notify()
	}
}

func (host *hostSession) dropRequestOfLocked(outgoing *sender) bool {
	index := slices.IndexFunc(host.requests, func(waiting *request) bool { return waiting.sender == outgoing })
	if index < 0 {
		return false
	}
	host.requests[index].timer.Stop()
	host.requests = slices.Delete(host.requests, index, index+1)
	return true
}

// queueChanged shares a new queue with the online guests, with the acks each is owed.
func (host *hostSession) queueChanged(state queue.State) {
	host.mutex.Lock()
	fingerprint := fingerprintOf(state)
	if fingerprint == host.fingerprint {
		host.mutex.Unlock()
		return
	}
	host.fingerprint = fingerprint
	host.state = state
	host.version++
	for _, guest := range host.members {
		host.sendQueueLocked(guest)
	}
	host.mutex.Unlock()
}

func (host *hostSession) sendQueueLocked(guest *member) {
	if guest.sender == nil {
		return
	}
	guest.sender.send(wireMessage{
		Type:    wireQueue,
		Queue:   &host.state,
		Version: host.version,
		Origin:  host.self.ID,
		Acks:    guest.unacked,
	})
	guest.unacked = nil
}

func (host *hostSession) reportPlayback(report PlaybackReport) {
	host.mutex.Lock()
	defer host.mutex.Unlock()
	playback := Playback(report)
	host.playback = &playback
	for _, guest := range host.members {
		if guest.sender != nil {
			guest.sender.send(wireMessage{Type: wirePlayback, Playback: &playback})
		}
	}
}

func (host *hostSession) rosterLocked() []Member {
	roster := make([]Member, 0, len(host.members)+1)
	self := host.self
	if host.party.enabled {
		self.Sync = &MemberSync{Synced: true, Quality: 1}
	}
	roster = append(roster, self)
	for _, guest := range host.members {
		roster = append(roster, guest.view())
	}
	return roster
}

func (host *hostSession) broadcastRosterLocked() {
	message := wireMessage{Type: wireRoster, Members: host.rosterLocked()}
	for _, guest := range host.members {
		if guest.sender != nil {
			guest.sender.send(message)
		}
	}
}

// fill writes the host's view into state.
func (host *hostSession) fill(state *State) {
	host.mutex.Lock()
	defer host.mutex.Unlock()
	state.Role = RoleHost
	state.Status = StatusOpen
	state.Self = host.self
	state.Members = host.rosterLocked()
	for _, waiting := range host.requests {
		state.Requests = append(state.Requests, waiting.view())
	}
	state.JoinCode = host.joinCode
	state.QRText = host.qrText
	state.Address = host.invitation.Endpoint()
}

// stop ends the jam and tells everyone.
func (host *hostSession) stop() {
	host.mutex.Lock()
	for _, guest := range host.members {
		if guest.sender != nil {
			guest.sender.send(wireMessage{Type: wireBye})
			guest.sender.finish()
		}
	}
	for _, waiting := range host.requests {
		waiting.timer.Stop()
		waiting.sender.send(wireMessage{Type: wireBye})
		waiting.sender.finish()
	}
	host.mutex.Unlock()
	if host.stopAdvertising != nil {
		host.stopAdvertising()
	}
	_ = host.listener.Close()
}
