package jam

import (
	"context"
	"fmt"
	"net"
	"strconv"
	"strings"
	"time"

	"github.com/grandcat/zeroconf"
)

const (
	// zeroconf reports a service once and never again, and drops goodbyes, so a
	// browse runs for a while, then starts over to see who is still there.
	mdnsBrowseWindow = 6 * time.Second
	mdnsBrowsePause  = time.Second
)

// MDNSDiscovery finds jams with multicast DNS (pure Go). It needs the
// platform to allow multicast and to let the process list its network
// interfaces, which Android does not; there NsdManager does this job.
type MDNSDiscovery struct{}

// Advertise registers the jam as a DNS-SD service.
func (MDNSDiscovery) Advertise(announcement Announcement) (func(), error) {
	properties := []string{
		propertyVersion + "=" + strconv.Itoa(protocolVersion),
		propertyHostName + "=" + announcement.HostName,
	}
	server, err := zeroconf.Register(announcement.Instance, serviceType, serviceDomain, announcement.Port, properties, nil)
	if err != nil {
		return nil, fmt.Errorf("jam: advertise: %w", err)
	}
	return server.Shutdown, nil
}

// Browse looks for jams until stop is called.
func (MDNSDiscovery) Browse(onEvent func(DiscoveryEvent)) (func(), error) {
	resolver, err := zeroconf.NewResolver(nil)
	if err != nil {
		return nil, fmt.Errorf("jam: browse: %w", err)
	}
	ctx, cancel := context.WithCancel(context.Background())
	go browseRepeatedly(ctx, resolver, onEvent)
	return cancel, nil
}

func browseRepeatedly(ctx context.Context, resolver *zeroconf.Resolver, onEvent func(DiscoveryEvent)) {
	known := map[string]Nearby{}
	for ctx.Err() == nil {
		seen := browseOnce(ctx, resolver, known, onEvent)
		reportGone(known, seen, onEvent)
		select {
		case <-ctx.Done():
		case <-time.After(mdnsBrowsePause):
		}
	}
}

// browseOnce reports new services right away and returns every instance it saw.
func browseOnce(ctx context.Context, resolver *zeroconf.Resolver, known map[string]Nearby, onEvent func(DiscoveryEvent)) map[string]bool {
	window, cancel := context.WithTimeout(ctx, mdnsBrowseWindow)
	defer cancel()
	entries := make(chan *zeroconf.ServiceEntry)
	seen := map[string]bool{}
	if resolver.Browse(window, serviceType, serviceDomain, entries) != nil {
		return seen
	}
	for {
		select {
		case entry := <-entries:
			if entry == nil {
				return seen
			}
			nearby, ok := nearbyOf(entry)
			if !ok {
				continue
			}
			seen[nearby.ID] = true
			if known[nearby.ID] != nearby {
				known[nearby.ID] = nearby
				onEvent(DiscoveryEvent{Nearby: nearby})
			}
		case <-window.Done():
			return seen
		}
	}
}

func reportGone(known map[string]Nearby, seen map[string]bool, onEvent func(DiscoveryEvent)) {
	for instance, nearby := range known {
		if seen[instance] {
			continue
		}
		delete(known, instance)
		onEvent(DiscoveryEvent{Nearby: nearby, Gone: true})
	}
}

func nearbyOf(entry *zeroconf.ServiceEntry) (Nearby, bool) {
	if len(entry.AddrIPv4) == 0 || entry.Port == 0 {
		return Nearby{}, false
	}
	properties := parseProperties(entry.Text)
	name := properties[propertyHostName]
	if name == "" {
		name = entry.Instance
	}
	return Nearby{
		ID:      entry.Instance,
		Name:    name,
		Address: net.JoinHostPort(entry.AddrIPv4[0].String(), strconv.Itoa(entry.Port)),
	}, true
}

func parseProperties(records []string) map[string]string {
	properties := map[string]string{}
	for _, record := range records {
		key, value, found := strings.Cut(record, "=")
		if found {
			properties[key] = value
		}
	}
	return properties
}
