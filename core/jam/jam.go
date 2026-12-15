// Package jam is a local jam session: people in one room share a queue
// without accounts or internet. One phone, the host, plays; the others are
// remotes that see the queue and add songs to it, also while they are
// disconnected.
//
// It sits next to core/together instead of inside it. Listen Together is
// built around public Nostr relays, WebRTC and a signed identity, and every
// part of its room code assumes them, so a second transport there would have
// meant rewriting it. A jam keeps the parts that carry over: the queue state
// (queue.State, one Lamport version and origin, so everyone converges) and
// the approval model (the host decides who joins), and replaces the rest with
// what a room needs: mDNS to find the host, a WebSocket to talk to it, a join
// code to get in.
//
// The host owns the queue. Guests never write to it directly; they send "add"
// requests the host applies in order and acknowledges inside the next queue
// message. A guest keeps its unacknowledged adds and sends them again when it
// reconnects, and the host ignores repeats, so adds made offline merge into
// the queue exactly once. Transport and discovery are interfaces, so Bluetooth
// or Wi-Fi Direct can be added by the platform, and the message set ignores
// unknown types, so the party speaker (every phone plays, #62) can add clock
// sync messages later.
package jam

import (
	"crypto/rand"
	"encoding/hex"
	"errors"
	"fmt"
	"log/slog"
	"net"
	"net/http"
	"net/netip"
	"slices"
	"strings"
	"sync"
	"time"
	"unicode/utf8"

	"github.com/letsmoe/drift/core/music"
	"github.com/letsmoe/drift/core/queue"
)

const (
	maxNameLength = 40
	defaultName   = "Guest"
)

// Errors apps can tell apart.
var (
	ErrNotInJam      = errors.New("you are not in a jam")
	ErrSessionOver   = errors.New("the jam is over")
	ErrRequestGone   = errors.New("that request is gone")
	ErrUnknownNearby = errors.New("that jam is no longer nearby")
	ErrNoNetwork     = errors.New("this device is not on a local network")
)

// Role is what the user is in the jam.
type Role string

// Roles.
const (
	RoleNone  Role = ""
	RoleHost  Role = "host"
	RoleGuest Role = "guest"
)

// Status is how far a jam got.
type Status string

// Statuses.
const (
	StatusIdle Status = "idle"
	// StatusOpen is a host that accepts guests.
	StatusOpen Status = "open"
	// StatusConnecting is a guest on the way to the host.
	StatusConnecting Status = "connecting"
	// StatusAwaiting is a guest the host has to let in first.
	StatusAwaiting  Status = "awaiting"
	StatusConnected Status = "connected"
	// StatusReconnecting is a guest that lost the host and keeps trying.
	StatusReconnecting Status = "reconnecting"
	// StatusDeclined means the host did not let the guest in.
	StatusDeclined Status = "declined"
	// StatusClosed means the host ended the jam.
	StatusClosed Status = "closed"
	// StatusFailed means the guest could not join; State.Error says why.
	StatusFailed Status = "failed"
)

// Member is a person in the jam.
type Member struct {
	// ID is new for every jam, so the same person on two devices stays apart.
	ID     string `json:"id"`
	Name   string `json:"name"`
	Host   bool   `json:"host"`
	Online bool   `json:"online"`
	// Sync is how well the phone follows the party speaker's schedule; set while the party speaker is on.
	Sync *MemberSync `json:"sync,omitempty"`
}

// PendingAdd is a track a guest queued that the host has not confirmed yet.
type PendingAdd struct {
	RequestID string      `json:"requestId"`
	Track     music.Track `json:"track"`
}

// PlaybackReport is the host's player, reported by the app.
type PlaybackReport struct {
	EntryID         int64   `json:"entryId"`
	Paused          bool    `json:"paused"`
	PositionSeconds float64 `json:"positionSeconds"`
}

// Playback is what guests see of the host's player.
type Playback struct {
	EntryID         int64   `json:"entryId"`
	Paused          bool    `json:"paused"`
	PositionSeconds float64 `json:"positionSeconds"`
}

// State is everything apps render.
type State struct {
	Role   Role   `json:"role"`
	Status Status `json:"status"`
	// Error says why a jam failed; empty otherwise.
	Error string `json:"error"`
	Self  Member `json:"self"`
	// Members includes the host and the user, and guests who are offline for now.
	Members []Member `json:"members"`
	// Requests are guests waiting for the host to let them in; host only.
	Requests []Member `json:"requests"`
	// JoinCode, QRText and Address are the host's ways in; host only.
	JoinCode string `json:"joinCode"`
	QRText   string `json:"qrText"`
	Address  string `json:"address"`
	// Queue is the shared queue as the host last sent it; guests only.
	Queue *queue.State `json:"queue"`
	// Pending are the user's adds the host has not confirmed; guests only.
	Pending  []PendingAdd `json:"pending"`
	Playback *Playback    `json:"playback"`
	// Nearby are the jams found while browsing.
	Nearby []Nearby `json:"nearby"`
	// Party is the party speaker, in which every phone plays.
	Party PartyState `json:"party"`
}

// Queue is the host's playback queue; *queue.Queue is one.
type Queue interface {
	State() queue.State
	AddFrom(tracks []music.Track, addedBy string) queue.State
}

// Option configures New.
type Option func(*config)

type config struct {
	transport    Transport
	discovery    Discovery
	logger       *slog.Logger
	onState      func(State)
	localAddress func() (string, error)
	timing       timing

	clock           Clock
	audioProbe      AudioProbe
	audioHandler    http.Handler
	partyActionLead time.Duration
	partyEntryLead  time.Duration
}

// timing holds the waits the tests shorten.
type timing struct {
	helloTimeout     time.Duration
	approvalTimeout  time.Duration
	reconnectDelay   time.Duration
	maxReconnect     time.Duration
	connectAttempts  int
	dialTimeout      time.Duration
	maxSecretFailure int
}

func defaultTiming() timing {
	return timing{
		helloTimeout:     5 * time.Second,
		approvalTimeout:  3 * time.Minute,
		reconnectDelay:   time.Second,
		maxReconnect:     5 * time.Second,
		connectAttempts:  3,
		dialTimeout:      5 * time.Second,
		maxSecretFailure: 10,
	}
}

// WithTransport replaces the WebSocket transport.
func WithTransport(transport Transport) Option {
	return func(settings *config) { settings.transport = transport }
}

// WithDiscovery replaces the mDNS discovery, e.g. with the platform's.
func WithDiscovery(discovery Discovery) Option {
	return func(settings *config) { settings.discovery = discovery }
}

// WithLogger sets where connection problems are logged.
func WithLogger(logger *slog.Logger) Option {
	return func(settings *config) { settings.logger = logger }
}

// WithOnState registers a callback for every change of State. Calls are
// serialized and run without any jam lock held.
func WithOnState(onState func(State)) Option {
	return func(settings *config) { settings.onState = onState }
}

// WithLocalAddress replaces the lookup of the device's local IPv4 address,
// which the platform has to supply where Go cannot list interfaces (Android).
func WithLocalAddress(localAddress func() (string, error)) Option {
	return func(settings *config) { settings.localAddress = localAddress }
}

// WithClock replaces the monotonic clock, which tests drive by hand and
// platforms may want to share with their player.
func WithClock(clock Clock) Option {
	return func(settings *config) { settings.clock = clock }
}

// WithAudioProbe sets how the jam identifies the audio a device plays for a
// video, which party speaker phones compare to make sure they play the same file.
func WithAudioProbe(probe AudioProbe) Option {
	return func(settings *config) { settings.audioProbe = probe }
}

// WithAudioHandler serves audio to guests from the host's port, at
// GET /stream/{videoId}?token=<guest token>: a guest that cannot resolve a song
// itself, or would pick another file, plays the host's. It is the stream proxy's handler.
func WithAudioHandler(handler http.Handler) Option {
	return func(settings *config) { settings.audioHandler = handler }
}

// WithPartyLeads sets how far ahead the host schedules an action (pause,
// seek, resume) and a new song; the song needs more time to load.
func WithPartyLeads(action, entry time.Duration) Option {
	return func(settings *config) {
		settings.partyActionLead = action
		settings.partyEntryLead = entry
	}
}

func withTiming(adjust func(*timing)) Option {
	return func(settings *config) { adjust(&settings.timing) }
}

// Jam is safe for concurrent use. A device is in one jam at a time.
type Jam struct {
	queue    Queue
	config   config
	deviceID string
	party    *partyController

	notifyMutex sync.Mutex

	mutex        sync.Mutex
	host         *hostSession
	guest        *guestSession
	nearby       map[string]Nearby
	stopBrowsing func()
}

// New returns a jam manager. The queue is the one the host plays and guests'
// adds go into; a device that only ever joins may pass nil.
func New(playbackQueue Queue, options ...Option) *Jam {
	settings := config{
		transport:    WebSocketTransport{},
		discovery:    MDNSDiscovery{},
		logger:       slog.Default(),
		onState:      func(State) {},
		localAddress: detectLocalAddress,
		timing:       defaultTiming(),

		clock:           MonotonicClock,
		partyActionLead: defaultActionLead,
		partyEntryLead:  defaultEntryLead,
	}
	for _, option := range options {
		option(&settings)
	}
	return &Jam{
		queue:    playbackQueue,
		config:   settings,
		deviceID: randomHex(8),
		party:    newPartyController(settings.clock),
		nearby:   map[string]Nearby{},
	}
}

// Host starts a jam of the user's own and announces it on the local network.
// An open jam, hosted or joined, ends first.
func (jam *Jam) Host(name string) error {
	if jam.queue == nil {
		return errors.New("jam: hosting needs a queue")
	}
	jam.Leave()
	host, err := startHost(jam, cleanName(name))
	if err != nil {
		return err
	}
	jam.mutex.Lock()
	jam.host = host
	jam.mutex.Unlock()
	jam.notify()
	return nil
}

// Join enters the jam a join code or the text of its QR code points to. The
// code holds the host's secret, so the host lets the guest in at once.
func (jam *Jam) Join(code, name string) error {
	invitation, err := ParseCode(code)
	if err != nil {
		return err
	}
	jam.startGuest(invitation.Endpoint(), invitation.Secret, name)
	return nil
}

// JoinNearby enters a jam found by browsing. Without the secret, the host has
// to accept the guest first.
func (jam *Jam) JoinNearby(nearbyID, name string) error {
	jam.mutex.Lock()
	found, ok := jam.nearby[nearbyID]
	jam.mutex.Unlock()
	if !ok {
		return ErrUnknownNearby
	}
	jam.startGuest(found.Address, "", name)
	return nil
}

func (jam *Jam) startGuest(endpoint, secret, name string) {
	jam.Leave()
	guest := newGuest(jam, endpoint, secret, cleanName(name))
	jam.party.useClock(guest.estimator)
	jam.mutex.Lock()
	jam.guest = guest
	jam.mutex.Unlock()
	go guest.run()
	jam.notify()
}

// Leave ends the jam: a host tells the guests, a guest tells the host.
func (jam *Jam) Leave() {
	jam.mutex.Lock()
	host, guest := jam.host, jam.guest
	jam.host, jam.guest = nil, nil
	jam.mutex.Unlock()
	jam.party.reset()
	if host != nil {
		host.stop()
	}
	if guest != nil {
		guest.stop()
	}
	if host != nil || guest != nil {
		jam.notify()
	}
}

// Approve lets a waiting guest in.
func (jam *Jam) Approve(requestID string) error {
	host := jam.currentHost()
	if host == nil {
		return ErrRequestGone
	}
	return host.approve(requestID)
}

// Decline turns a waiting guest away for the rest of the jam.
func (jam *Jam) Decline(requestID string) {
	host := jam.currentHost()
	if host != nil {
		host.decline(requestID)
	}
}

// Add queues tracks in the jam. A host adds to its own queue. A guest's adds
// reach the host as soon as there is a connection, now or after a reconnect.
func (jam *Jam) Add(tracks []music.Track) error {
	jam.mutex.Lock()
	host, guest := jam.host, jam.guest
	jam.mutex.Unlock()
	if host != nil {
		jam.queue.AddFrom(tracks, "")
		return nil
	}
	if guest == nil {
		return ErrNotInJam
	}
	return guest.add(tracks)
}

// QueueChanged shares a change of the host's queue with the guests; call it
// with every queue state. Without a jam it does nothing.
func (jam *Jam) QueueChanged(state queue.State) {
	host := jam.currentHost()
	if host != nil {
		host.queueChanged(state)
	}
}

// ReportPlayback tells the guests what the host's player does: on every play,
// pause and seek, and every few seconds otherwise.
func (jam *Jam) ReportPlayback(report PlaybackReport) {
	host := jam.currentHost()
	if host != nil {
		host.reportPlayback(report)
	}
}

func (jam *Jam) currentHost() *hostSession {
	jam.mutex.Lock()
	defer jam.mutex.Unlock()
	return jam.host
}

// StartBrowsing looks for jams on the local network until StopBrowsing.
func (jam *Jam) StartBrowsing() error {
	jam.mutex.Lock()
	browsing := jam.stopBrowsing != nil
	jam.mutex.Unlock()
	if browsing {
		return nil
	}
	// Browse may report what it knows at once, so no lock is held here.
	stop, err := jam.config.discovery.Browse(jam.discoveryEvent)
	if err != nil {
		return err
	}
	jam.mutex.Lock()
	jam.stopBrowsing = stop
	jam.mutex.Unlock()
	return nil
}

// StopBrowsing stops the search and forgets what it found.
func (jam *Jam) StopBrowsing() {
	jam.mutex.Lock()
	stop := jam.stopBrowsing
	jam.stopBrowsing = nil
	jam.nearby = map[string]Nearby{}
	jam.mutex.Unlock()
	if stop != nil {
		stop()
	}
	jam.notify()
}

func (jam *Jam) discoveryEvent(event DiscoveryEvent) {
	jam.mutex.Lock()
	ownInstance := jam.ownInstanceLocked()
	if event.Nearby.ID == ownInstance {
		jam.mutex.Unlock()
		return
	}
	if event.Gone {
		delete(jam.nearby, event.Nearby.ID)
	} else {
		jam.nearby[event.Nearby.ID] = event.Nearby
	}
	jam.mutex.Unlock()
	jam.notify()
}

func (jam *Jam) ownInstanceLocked() string {
	if jam.host == nil {
		return ""
	}
	return jam.host.instance
}

// State returns what apps render.
func (jam *Jam) State() State {
	jam.mutex.Lock()
	host, guest := jam.host, jam.guest
	nearby := make([]Nearby, 0, len(jam.nearby))
	for _, found := range jam.nearby {
		nearby = append(nearby, found)
	}
	jam.mutex.Unlock()
	slices.SortFunc(nearby, func(first, second Nearby) int { return strings.Compare(first.ID, second.ID) })

	state := State{
		Status:   StatusIdle,
		Members:  []Member{},
		Requests: []Member{},
		Pending:  []PendingAdd{},
		Nearby:   nearby,
	}
	if host != nil {
		host.fill(&state)
	}
	if guest != nil {
		guest.fill(&state)
	}
	state.Party = jam.partyState(host, guest)
	return state
}

func (jam *Jam) notify() {
	jam.notifyMutex.Lock()
	defer jam.notifyMutex.Unlock()
	jam.config.onState(jam.State())
}

// Close ends the jam and the search.
func (jam *Jam) Close() {
	jam.Leave()
	jam.StopBrowsing()
}

func cleanName(name string) string {
	cleaned := strings.Join(strings.Fields(name), " ")
	if cleaned == "" {
		return defaultName
	}
	if utf8.RuneCountInString(cleaned) > maxNameLength {
		cleaned = string([]rune(cleaned)[:maxNameLength])
	}
	return cleaned
}

func randomHex(byteCount int) string {
	data := make([]byte, byteCount)
	_, _ = rand.Read(data)
	return hex.EncodeToString(data)
}

// detectLocalAddress finds a private IPv4 address of this device.
func detectLocalAddress() (string, error) {
	addresses, err := net.InterfaceAddrs()
	if err != nil {
		return "", fmt.Errorf("jam: list addresses: %w", err)
	}
	for _, address := range addresses {
		prefix, err := netip.ParsePrefix(address.String())
		if err != nil {
			continue
		}
		if prefix.Addr().Is4() && prefix.Addr().IsPrivate() {
			return prefix.Addr().String(), nil
		}
	}
	return "", ErrNoNetwork
}
