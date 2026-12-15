package mobile

import (
	"net"
	"strconv"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/letsmoe/drift/core/jam"
	"github.com/letsmoe/drift/core/queue"
)

// fakePlatform is Android's NSD stand-in: every phone sharing the network
// sees what the others announce.
type fakePlatform struct {
	network *fakePlatformNetwork
	address string

	mutex    sync.Mutex
	instance string
	sink     *JamNearbySink
}

type fakePlatformNetwork struct {
	mutex     sync.Mutex
	announced map[string]jam.Nearby
	phones    []*fakePlatform
}

func (platform *fakePlatform) LocalAddress() string { return platform.address }

func (platform *fakePlatform) Advertise(instance string, port int, hostName string) error {
	nearby := jam.Nearby{ID: instance, Name: hostName, Address: net.JoinHostPort("127.0.0.1", strconv.Itoa(port))}
	platform.mutex.Lock()
	platform.instance = instance
	platform.mutex.Unlock()
	platform.network.mutex.Lock()
	platform.network.announced[instance] = nearby
	phones := append([]*fakePlatform{}, platform.network.phones...)
	platform.network.mutex.Unlock()
	for _, phone := range phones {
		phone.hear(nearby)
	}
	return nil
}

func (platform *fakePlatform) hear(nearby jam.Nearby) {
	platform.mutex.Lock()
	sink := platform.sink
	platform.mutex.Unlock()
	if sink != nil {
		sink.Found(nearby.ID, nearby.Name, nearby.Address)
	}
}

func (platform *fakePlatform) StopAdvertising() {
	platform.mutex.Lock()
	instance := platform.instance
	platform.mutex.Unlock()
	platform.network.mutex.Lock()
	delete(platform.network.announced, instance)
	platform.network.mutex.Unlock()
}

func (platform *fakePlatform) StartBrowsing(sink *JamNearbySink) error {
	platform.mutex.Lock()
	platform.sink = sink
	platform.mutex.Unlock()
	platform.network.mutex.Lock()
	existing := make([]jam.Nearby, 0, len(platform.network.announced))
	for _, nearby := range platform.network.announced {
		existing = append(existing, nearby)
	}
	platform.network.mutex.Unlock()
	for _, nearby := range existing {
		sink.Found(nearby.ID, nearby.Name, nearby.Address)
	}
	return nil
}

func (platform *fakePlatform) StopBrowsing() {
	platform.mutex.Lock()
	platform.sink = nil
	platform.mutex.Unlock()
}

type jamRecorder struct {
	mutex  sync.Mutex
	latest string
}

func (recorder *jamRecorder) OnJamChanged(stateJSON string) {
	recorder.mutex.Lock()
	recorder.latest = stateJSON
	recorder.mutex.Unlock()
}

func (recorder *jamRecorder) state(t *testing.T) jam.State {
	t.Helper()
	recorder.mutex.Lock()
	latest := recorder.latest
	recorder.mutex.Unlock()
	if latest == "" {
		return jam.State{}
	}
	return decodeInto[jam.State](t, latest)
}

func waitUntil(t *testing.T, description string, condition func() bool) {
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

func openJamPhone(t *testing.T, network *fakePlatformNetwork) (*Core, *jamRecorder) {
	t.Helper()
	core, _ := openTestCore(t)
	recorder := &jamRecorder{}
	platform := &fakePlatform{network: network, address: "127.0.0.1"}
	network.mutex.Lock()
	network.phones = append(network.phones, platform)
	network.mutex.Unlock()
	core.SetJamListener(recorder)
	core.SetJamPlatform(platform)
	return core, recorder
}

func TestJamHostAndGuestThroughTheMobileCore(t *testing.T) {
	network := &fakePlatformNetwork{announced: map[string]jam.Nearby{}}
	host, hostEvents := openJamPhone(t, network)
	guest, guestEvents := openJamPhone(t, network)

	hostedJSON, err := host.JamHost("Hanna")
	if err != nil {
		t.Fatalf("JamHost: %v", err)
	}
	hosted := decodeInto[jam.State](t, hostedJSON)
	if hosted.Role != jam.RoleHost || hosted.JoinCode == "" || hosted.QRText == "" {
		t.Fatalf("hosted state = %+v", hosted)
	}

	if err := guest.JamStartBrowsing(); err != nil {
		t.Fatalf("JamStartBrowsing: %v", err)
	}
	waitUntil(t, "the jam is listed", func() bool { return len(guestEvents.state(t).Nearby) == 1 })
	if err := guest.JamJoinNearby(guestEvents.state(t).Nearby[0].ID, "Mia"); err != nil {
		t.Fatalf("JamJoinNearby: %v", err)
	}
	waitUntil(t, "host sees the request", func() bool { return len(hostEvents.state(t).Requests) == 1 })
	if err := host.JamApprove(hostEvents.state(t).Requests[0].ID); err != nil {
		t.Fatalf("JamApprove: %v", err)
	}
	waitUntil(t, "guest connected", func() bool { return guestEvents.state(t).Status == jam.StatusConnected })

	if err := guest.JamAdd(twoTracksJSON); err != nil {
		t.Fatalf("JamAdd: %v", err)
	}
	waitUntil(t, "tracks reach the host's queue", func() bool {
		return len(decodeInto[queue.State](t, host.QueueState()).Entries) == 2
	})
	entries := decodeInto[queue.State](t, host.QueueState()).Entries
	if entries[0].AddedBy != "Mia" || entries[1].AddedBy != "Mia" {
		t.Fatalf("addedBy = %q, %q", entries[0].AddedBy, entries[1].AddedBy)
	}
	waitUntil(t, "guest sees the confirmed queue", func() bool {
		state := guestEvents.state(t)
		return len(state.Pending) == 0 && state.Queue != nil && len(state.Queue.Entries) == 2
	})
}

func TestJamJoinWithAnInvalidCodeFails(t *testing.T) {
	core, _ := openTestCore(t)
	if err := core.JamJoin("not a code", "Mia"); err == nil {
		t.Fatalf("JamJoin accepted a bad code")
	}
}

func TestJamStateOutsideAJamHasNoNullLists(t *testing.T) {
	core, _ := openTestCore(t)
	state := core.JamState()
	for _, field := range []string{`"members":[]`, `"requests":[]`, `"pending":[]`, `"nearby":[]`} {
		if !strings.Contains(state, field) {
			t.Fatalf("state %s lacks %s", state, field)
		}
	}
}
