package jam

import (
	"context"
	"errors"
	"io"
	"log/slog"
	"net"
	"strconv"
	"sync"
	"sync/atomic"
	"testing"
	"time"

	"github.com/letsmoe/drift/core/music"
	"github.com/letsmoe/drift/core/queue"
)

// fakeNetwork stands in for mDNS: announcements reach every browser.
type fakeNetwork struct {
	mutex      sync.Mutex
	announced  map[string]Nearby
	browsers   map[int]func(DiscoveryEvent)
	nextBrowse int
}

func newFakeNetwork() *fakeNetwork {
	return &fakeNetwork{announced: map[string]Nearby{}, browsers: map[int]func(DiscoveryEvent){}}
}

func (network *fakeNetwork) Advertise(announcement Announcement) (func(), error) {
	nearby := Nearby{
		ID:      announcement.Instance,
		Name:    announcement.HostName,
		Address: net.JoinHostPort("127.0.0.1", strconv.Itoa(announcement.Port)),
	}
	network.mutex.Lock()
	network.announced[nearby.ID] = nearby
	network.mutex.Unlock()
	network.broadcast(DiscoveryEvent{Nearby: nearby})
	return func() {
		network.mutex.Lock()
		delete(network.announced, nearby.ID)
		network.mutex.Unlock()
		network.broadcast(DiscoveryEvent{Nearby: nearby, Gone: true})
	}, nil
}

func (network *fakeNetwork) Browse(onEvent func(DiscoveryEvent)) (func(), error) {
	network.mutex.Lock()
	id := network.nextBrowse
	network.nextBrowse++
	network.browsers[id] = onEvent
	existing := make([]Nearby, 0, len(network.announced))
	for _, nearby := range network.announced {
		existing = append(existing, nearby)
	}
	network.mutex.Unlock()
	for _, nearby := range existing {
		onEvent(DiscoveryEvent{Nearby: nearby})
	}
	return func() {
		network.mutex.Lock()
		delete(network.browsers, id)
		network.mutex.Unlock()
	}, nil
}

func (network *fakeNetwork) broadcast(event DiscoveryEvent) {
	network.mutex.Lock()
	targets := make([]func(DiscoveryEvent), 0, len(network.browsers))
	for _, browser := range network.browsers {
		targets = append(targets, browser)
	}
	network.mutex.Unlock()
	for _, target := range targets {
		target(event)
	}
}

// switchableTransport is the WebSocket transport with a switch that makes the
// host unreachable, like leaving the Wi-Fi.
type switchableTransport struct {
	WebSocketTransport
	unreachable atomic.Bool
}

func (transport *switchableTransport) Dial(ctx context.Context, endpoint string) (Link, error) {
	if transport.unreachable.Load() {
		return nil, errors.New("network unreachable")
	}
	return transport.WebSocketTransport.Dial(ctx, endpoint)
}

type participant struct {
	jam       *Jam
	queue     *queue.Queue
	transport *switchableTransport
}

func newParticipant(t *testing.T, network *fakeNetwork, extra ...Option) *participant {
	t.Helper()
	person := &participant{
		transport: &switchableTransport{WebSocketTransport: WebSocketTransport{
			ListenAddress: "127.0.0.1:0",
			PingInterval:  200 * time.Millisecond,
		}},
	}
	person.queue = queue.New(queue.WithOnChange(func(state queue.State) { person.jam.QueueChanged(state) }))
	options := []Option{
		WithTransport(person.transport),
		WithDiscovery(network),
		WithLogger(slog.New(slog.NewTextHandler(io.Discard, nil))),
		WithLocalAddress(func() (string, error) { return "127.0.0.1", nil }),
		withTiming(func(settings *timing) {
			settings.reconnectDelay = 20 * time.Millisecond
			settings.maxReconnect = 60 * time.Millisecond
			settings.dialTimeout = time.Second
			settings.approvalTimeout = 5 * time.Second
		}),
	}
	person.jam = New(person.queue, append(options, extra...)...)
	t.Cleanup(person.jam.Close)
	return person
}

func waitFor(t *testing.T, description string, condition func() bool) {
	t.Helper()
	deadline := time.Now().Add(5 * time.Second)
	for time.Now().Before(deadline) {
		if condition() {
			return
		}
		time.Sleep(5 * time.Millisecond)
	}
	t.Fatalf("timed out waiting for %s", description)
}

func tracksNamed(videoIDs ...string) []music.Track {
	tracks := make([]music.Track, len(videoIDs))
	for position, videoID := range videoIDs {
		tracks[position] = music.Track{VideoID: videoID, Title: videoID}
	}
	return tracks
}

func queuedIDs(state queue.State) []string {
	ids := make([]string, len(state.Entries))
	for position, entry := range state.Entries {
		ids[position] = entry.Track.VideoID
	}
	return ids
}

func equalIDs(first, second []string) bool {
	if len(first) != len(second) {
		return false
	}
	for position := range first {
		if first[position] != second[position] {
			return false
		}
	}
	return true
}

func guestQueueIs(guest *Jam, want ...string) func() bool {
	return func() bool {
		state := guest.State()
		return state.Queue != nil && equalIDs(queuedIDs(*state.Queue), want)
	}
}

func hostQueueIs(host *participant, want ...string) func() bool {
	return func() bool { return equalIDs(queuedIDs(host.queue.State()), want) }
}

func statusIs(jam *Jam, want Status) func() bool {
	return func() bool { return jam.State().Status == want }
}

// startJam hosts a jam and has a guest join it with the join code.
func startJam(t *testing.T) (host, guest *participant) {
	t.Helper()
	network := newFakeNetwork()
	host = newParticipant(t, network)
	guest = newParticipant(t, network)
	if err := host.jam.Host("Hanna"); err != nil {
		t.Fatalf("Host: %v", err)
	}
	if err := guest.jam.Join(host.jam.State().JoinCode, "Mia"); err != nil {
		t.Fatalf("Join: %v", err)
	}
	waitFor(t, "guest connected", statusIs(guest.jam, StatusConnected))
	return host, guest
}

func TestGuestJoinsWithTheCodeAndSeesTheHostsQueue(t *testing.T) {
	network := newFakeNetwork()
	host := newParticipant(t, network)
	guest := newParticipant(t, network)
	host.queue.Play(tracksNamed("a", "b"), music.ItemKindSong, 0, "")
	if err := host.jam.Host("Hanna"); err != nil {
		t.Fatalf("Host: %v", err)
	}

	hosted := host.jam.State()
	if hosted.Role != RoleHost || hosted.Status != StatusOpen || hosted.JoinCode == "" || hosted.QRText == "" {
		t.Fatalf("host state = %+v", hosted)
	}
	if err := guest.jam.Join(hosted.JoinCode, "Mia"); err != nil {
		t.Fatalf("Join: %v", err)
	}

	waitFor(t, "guest sees the queue", guestQueueIs(guest.jam, "a", "b"))
	joined := guest.jam.State()
	if joined.Role != RoleGuest || joined.Status != StatusConnected || len(joined.Members) != 2 {
		t.Fatalf("guest state = %+v", joined)
	}
	waitFor(t, "host lists the guest", func() bool { return len(host.jam.State().Members) == 2 })
	if names := host.jam.State().Members; names[0].Name != "Hanna" || !names[0].Host || names[1].Name != "Mia" {
		t.Fatalf("host members = %+v", names)
	}
}

func TestNearbyGuestWaitsForTheHostToApprove(t *testing.T) {
	network := newFakeNetwork()
	host := newParticipant(t, network)
	guest := newParticipant(t, network)
	if err := host.jam.Host("Hanna"); err != nil {
		t.Fatalf("Host: %v", err)
	}
	if err := guest.jam.StartBrowsing(); err != nil {
		t.Fatalf("StartBrowsing: %v", err)
	}
	waitFor(t, "the jam is listed", func() bool { return len(guest.jam.State().Nearby) == 1 })
	nearby := guest.jam.State().Nearby[0]
	if nearby.Name != "Hanna" {
		t.Fatalf("nearby = %+v", nearby)
	}

	if err := guest.jam.JoinNearby(nearby.ID, "Mia"); err != nil {
		t.Fatalf("JoinNearby: %v", err)
	}
	waitFor(t, "guest awaits approval", statusIs(guest.jam, StatusAwaiting))
	waitFor(t, "host sees the request", func() bool { return len(host.jam.State().Requests) == 1 })
	request := host.jam.State().Requests[0]
	if request.Name != "Mia" {
		t.Fatalf("request = %+v", request)
	}

	if err := host.jam.Approve(request.ID); err != nil {
		t.Fatalf("Approve: %v", err)
	}
	waitFor(t, "guest connected", statusIs(guest.jam, StatusConnected))
	if requests := host.jam.State().Requests; len(requests) != 0 {
		t.Fatalf("requests after approving = %+v", requests)
	}
}

func TestDeclinedGuestStaysOut(t *testing.T) {
	network := newFakeNetwork()
	host := newParticipant(t, network)
	guest := newParticipant(t, network)
	if err := host.jam.Host("Hanna"); err != nil {
		t.Fatalf("Host: %v", err)
	}
	_ = guest.jam.StartBrowsing()
	waitFor(t, "the jam is listed", func() bool { return len(guest.jam.State().Nearby) == 1 })
	nearbyID := guest.jam.State().Nearby[0].ID
	_ = guest.jam.JoinNearby(nearbyID, "Mia")
	waitFor(t, "host sees the request", func() bool { return len(host.jam.State().Requests) == 1 })

	host.jam.Decline(host.jam.State().Requests[0].ID)

	waitFor(t, "guest declined", statusIs(guest.jam, StatusDeclined))
	_ = guest.jam.JoinNearby(nearbyID, "Mia")
	waitFor(t, "declined again without asking", statusIs(guest.jam, StatusDeclined))
	if requests := host.jam.State().Requests; len(requests) != 0 {
		t.Fatalf("a declined device asked again: %+v", requests)
	}
}

func TestQueueingWorksBothWays(t *testing.T) {
	host, guest := startJam(t)
	host.queue.Play(tracksNamed("a"), music.ItemKindSong, 0, "")
	waitFor(t, "guest sees the host's song", guestQueueIs(guest.jam, "a"))

	if err := guest.jam.Add(tracksNamed("b", "c")); err != nil {
		t.Fatalf("Add: %v", err)
	}

	waitFor(t, "host queue has the guest's songs", hostQueueIs(host, "a", "b", "c"))
	entries := host.queue.State().Entries
	if entries[0].AddedBy != "" || entries[1].AddedBy != "Mia" || entries[2].AddedBy != "Mia" {
		t.Fatalf("addedBy = %q, %q, %q", entries[0].AddedBy, entries[1].AddedBy, entries[2].AddedBy)
	}
	waitFor(t, "guest sees its songs confirmed", func() bool {
		state := guest.jam.State()
		return len(state.Pending) == 0 && state.Queue != nil && equalIDs(queuedIDs(*state.Queue), []string{"a", "b", "c"})
	})
	if added := guest.jam.State().Queue.Entries[1].AddedBy; added != "Mia" {
		t.Fatalf("guest sees addedBy %q", added)
	}

	host.queue.Add(tracksNamed("d"))
	waitFor(t, "guest sees the host's later song", guestQueueIs(guest.jam, "a", "b", "c", "d"))
}

func TestHostPlaybackReachesTheGuest(t *testing.T) {
	host, guest := startJam(t)
	host.queue.Play(tracksNamed("a"), music.ItemKindSong, 0, "")
	entryID := host.queue.State().Entries[0].ID

	host.jam.ReportPlayback(PlaybackReport{EntryID: entryID, Paused: true, PositionSeconds: 12})

	waitFor(t, "guest sees the player", func() bool {
		playback := guest.jam.State().Playback
		return playback != nil && playback.Paused && playback.EntryID == entryID && playback.PositionSeconds == 12
	})
}

func TestGuestLeavingShowsOfflineAndHostLeavingClosesTheJam(t *testing.T) {
	host, guest := startJam(t)
	waitFor(t, "host lists the guest", func() bool { return len(host.jam.State().Members) == 2 })

	guest.jam.Leave()
	waitFor(t, "guest shown offline", func() bool {
		members := host.jam.State().Members
		return len(members) == 2 && !members[1].Online
	})
	if state := guest.jam.State(); state.Role != RoleNone || state.Status != StatusIdle {
		t.Fatalf("guest state after leaving = %+v", state)
	}

	other := newParticipant(t, newFakeNetwork())
	if err := other.jam.Join(host.jam.State().JoinCode, "Noa"); err != nil {
		t.Fatalf("Join: %v", err)
	}
	waitFor(t, "second guest connected", statusIs(other.jam, StatusConnected))
	host.jam.Leave()
	waitFor(t, "second guest told", statusIs(other.jam, StatusClosed))
}

func TestOfflineAddsWaitAndMergeAfterReconnecting(t *testing.T) {
	host, guest := startJam(t)
	host.queue.Play(tracksNamed("a"), music.ItemKindSong, 0, "")
	waitFor(t, "guest sees the host's song", guestQueueIs(guest.jam, "a"))

	guest.transport.unreachable.Store(true)
	dropGuestLink(guest)
	waitFor(t, "guest reconnecting", statusIs(guest.jam, StatusReconnecting))
	waitFor(t, "host shows the guest offline", func() bool { return !host.jam.State().Members[1].Online })

	if err := guest.jam.Add(tracksNamed("b", "c")); err != nil {
		t.Fatalf("Add while offline: %v", err)
	}
	host.queue.Add(tracksNamed("h"))
	if pending := guest.jam.State().Pending; len(pending) != 2 {
		t.Fatalf("pending = %+v, want the two offline adds", pending)
	}
	if !equalIDs(queuedIDs(host.queue.State()), []string{"a", "h"}) {
		t.Fatalf("host queue changed by offline adds: %v", queuedIDs(host.queue.State()))
	}

	guest.transport.unreachable.Store(false)

	waitFor(t, "host queue merged", hostQueueIs(host, "a", "h", "b", "c"))
	waitFor(t, "guest caught up", func() bool {
		state := guest.jam.State()
		return state.Status == StatusConnected && len(state.Pending) == 0 &&
			state.Queue != nil && equalIDs(queuedIDs(*state.Queue), []string{"a", "h", "b", "c"})
	})
	if requests := host.jam.State().Requests; len(requests) != 0 {
		t.Fatalf("returning guest was asked about again: %+v", requests)
	}
}

func TestReturningNearbyGuestNeedsNoNewApproval(t *testing.T) {
	network := newFakeNetwork()
	host := newParticipant(t, network)
	guest := newParticipant(t, network)
	_ = host.jam.Host("Hanna")
	_ = guest.jam.StartBrowsing()
	waitFor(t, "the jam is listed", func() bool { return len(guest.jam.State().Nearby) == 1 })
	_ = guest.jam.JoinNearby(guest.jam.State().Nearby[0].ID, "Mia")
	waitFor(t, "host sees the request", func() bool { return len(host.jam.State().Requests) == 1 })
	_ = host.jam.Approve(host.jam.State().Requests[0].ID)
	waitFor(t, "guest connected", statusIs(guest.jam, StatusConnected))

	dropGuestLink(guest)

	waitFor(t, "guest back without a new request", func() bool {
		members := host.jam.State().Members
		return guest.jam.State().Status == StatusConnected && len(members) == 2 && members[1].Online
	})
	if requests := host.jam.State().Requests; len(requests) != 0 {
		t.Fatalf("requests = %+v", requests)
	}
}

func TestRepeatedAddIsQueuedOnce(t *testing.T) {
	host, guest := startJam(t)
	track := tracksNamed("b")[0]
	guest.jam.mutex.Lock()
	outgoing := guest.jam.guest.outgoing
	guest.jam.mutex.Unlock()

	repeated := wireMessage{Type: wireAdd, RequestID: "twice", Track: &track}
	outgoing.send(repeated)
	outgoing.send(repeated)
	outgoing.send(wireMessage{Type: "clock"})
	outgoing.send(wireMessage{Type: wireAdd, RequestID: "other", Track: &track})

	waitFor(t, "host queue", hostQueueIs(host, "b", "b"))
	time.Sleep(100 * time.Millisecond)
	if ids := queuedIDs(host.queue.State()); !equalIDs(ids, []string{"b", "b"}) {
		t.Fatalf("host queue = %v, want the repeat ignored", ids)
	}
}

func TestWrongSecretIsRefused(t *testing.T) {
	network := newFakeNetwork()
	host := newParticipant(t, network)
	guest := newParticipant(t, network)
	_ = host.jam.Host("Hanna")
	invitation, err := ParseCode(host.jam.State().JoinCode)
	if err != nil {
		t.Fatalf("ParseCode: %v", err)
	}
	invitation.Secret = "00000000"
	code, err := invitation.Code()
	if err != nil {
		t.Fatalf("Code: %v", err)
	}

	_ = guest.jam.Join(code, "Mia")

	waitFor(t, "guest refused", statusIs(guest.jam, StatusFailed))
	if guest.jam.State().Error == "" {
		t.Fatalf("a refused guest should be told why")
	}
}

func TestUnreachableHostFailsTheJoin(t *testing.T) {
	network := newFakeNetwork()
	host := newParticipant(t, network)
	guest := newParticipant(t, network)
	_ = host.jam.Host("Hanna")
	code := host.jam.State().JoinCode
	host.jam.Leave()

	_ = guest.jam.Join(code, "Mia")

	waitFor(t, "join failed", statusIs(guest.jam, StatusFailed))
	if guest.jam.State().Error != unreachableMessage {
		t.Fatalf("error = %q", guest.jam.State().Error)
	}
}

func TestSessionWithoutAQueueCannotHost(t *testing.T) {
	guestOnly := New(nil)
	if err := guestOnly.Host("Hanna"); err == nil {
		t.Fatalf("hosting without a queue succeeded")
	}
	if err := guestOnly.Add(tracksNamed("a")); !errors.Is(err, ErrNotInJam) {
		t.Fatalf("Add outside a jam = %v", err)
	}
}

// dropGuestLink cuts the guest's connection the way a lost Wi-Fi would.
func dropGuestLink(guest *participant) {
	guest.jam.mutex.Lock()
	outgoing := guest.jam.guest.outgoing
	guest.jam.mutex.Unlock()
	_ = outgoing.link.Close()
}
