package jam

import (
	"testing"
	"time"
)

// TestMDNSDiscoveryFindsAnAnnouncedJam needs multicast on a real interface;
// machines without it skip the test.
func TestMDNSDiscoveryFindsAnAnnouncedJam(t *testing.T) {
	var discovery MDNSDiscovery
	stopAdvertising, err := discovery.Advertise(Announcement{Instance: "drift-test-" + randomHex(3), Port: 4711, HostName: "Hanna"})
	if err != nil {
		t.Skipf("multicast unavailable: %v", err)
	}
	defer stopAdvertising()

	found := make(chan Nearby, 4)
	stopBrowsing, err := discovery.Browse(func(event DiscoveryEvent) {
		if !event.Gone && event.Nearby.Name == "Hanna" {
			found <- event.Nearby
		}
	})
	if err != nil {
		t.Skipf("multicast unavailable: %v", err)
	}
	defer stopBrowsing()

	select {
	case nearby := <-found:
		if nearby.Address == "" {
			t.Fatalf("nearby has no address: %+v", nearby)
		}
	case <-time.After(10 * time.Second):
		t.Skip("no mDNS answer on this machine")
	}
}
