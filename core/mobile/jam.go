package mobile

import (
	"fmt"
	"strings"

	"github.com/letsmoe/drift/core/jam"
	"github.com/letsmoe/drift/core/music"
)

// JamListener receives every change of the jam. Implemented in Kotlin.
type JamListener interface {
	// OnJamChanged receives jam.State as JSON.
	OnJamChanged(stateJSON string)
}

// JamPlatform is what the platform does for jams, because the Go resolver
// cannot list network interfaces on Android: the address of the device on the
// local network, and announcing and finding jams with NsdManager. Implemented
// in Kotlin; without one, the core uses pure-Go mDNS.
type JamPlatform interface {
	// LocalAddress is the device's IPv4 address on the local network, or empty without one.
	LocalAddress() string
	// Advertise announces a jam until StopAdvertising.
	Advertise(instance string, port int, hostName string) error
	StopAdvertising()
	// StartBrowsing looks for jams until StopBrowsing, reporting them to sink.
	StartBrowsing(sink *JamNearbySink) error
	StopBrowsing()
}

// JamNearbySink takes the jams a platform finds.
type JamNearbySink struct {
	onEvent func(jam.DiscoveryEvent)
}

// Found reports a jam; address is "ip:port".
func (sink *JamNearbySink) Found(instance, hostName, address string) {
	sink.onEvent(jam.DiscoveryEvent{Nearby: jam.Nearby{ID: instance, Name: hostName, Address: address}})
}

// Lost reports that a jam went away.
func (sink *JamNearbySink) Lost(instance string) {
	sink.onEvent(jam.DiscoveryEvent{Nearby: jam.Nearby{ID: instance}, Gone: true})
}

// platformDiscovery runs jam discovery through the platform.
type platformDiscovery struct {
	platform JamPlatform
}

func (discovery platformDiscovery) Advertise(announcement jam.Announcement) (func(), error) {
	err := discovery.platform.Advertise(announcement.Instance, announcement.Port, announcement.HostName)
	if err != nil {
		return nil, fmt.Errorf("announce jam: %w", err)
	}
	return discovery.platform.StopAdvertising, nil
}

func (discovery platformDiscovery) Browse(onEvent func(jam.DiscoveryEvent)) (func(), error) {
	err := discovery.platform.StartBrowsing(&JamNearbySink{onEvent: onEvent})
	if err != nil {
		return nil, fmt.Errorf("browse jams: %w", err)
	}
	return discovery.platform.StopBrowsing, nil
}

// SetJamListener sets where jam changes go; call it before the first jam call.
func (core *Core) SetJamListener(listener JamListener) {
	core.jamMutex.Lock()
	defer core.jamMutex.Unlock()
	core.jamListener = listener
}

// SetJamPlatform hands in the platform's discovery and address lookup. Call it
// before the first jam call; a jam that already exists is ended.
func (core *Core) SetJamPlatform(platform JamPlatform) {
	core.jamMutex.Lock()
	previous := core.jamSession
	core.jamSession = nil
	core.jamPlatform = platform
	core.jamMutex.Unlock()
	if previous != nil {
		previous.Close()
	}
}

// currentJam is the jam if one was created; the queue reports to it.
func (core *Core) currentJam() *jam.Jam {
	core.jamMutex.Lock()
	defer core.jamMutex.Unlock()
	return core.jamSession
}

// requireJam creates the jam on first use.
func (core *Core) requireJam() *jam.Jam {
	core.jamMutex.Lock()
	defer core.jamMutex.Unlock()
	if core.jamSession != nil {
		return core.jamSession
	}
	options := []jam.Option{
		jam.WithLogger(core.logger),
		jam.WithOnState(core.emitJamState),
		jam.WithAudioProbe(core.jamAudioProbe),
		jam.WithAudioHandler(core.proxy.BestHandler()),
	}
	if core.jamPlatform != nil {
		options = append(options,
			jam.WithDiscovery(platformDiscovery{platform: core.jamPlatform}),
			jam.WithLocalAddress(platformLocalAddress(core.jamPlatform)),
		)
	}
	core.jamSession = jam.New(core.queue, options...)
	return core.jamSession
}

func platformLocalAddress(platform JamPlatform) func() (string, error) {
	return func() (string, error) {
		address := strings.TrimSpace(platform.LocalAddress())
		if address == "" {
			return "", jam.ErrNoNetwork
		}
		return address, nil
	}
}

func (core *Core) emitJamState(state jam.State) {
	core.jamMutex.Lock()
	listener := core.jamListener
	core.jamMutex.Unlock()
	if listener != nil {
		listener.OnJamChanged(mustEncode(state))
	}
}

// JamState returns the current jam.State JSON.
func (core *Core) JamState() string {
	return mustEncode(core.requireJam().State())
}

// JamHost opens a jam of the user's own, announces it on the local network
// and returns the jam.State JSON with the join code.
func (core *Core) JamHost(name string) (string, error) {
	session := core.requireJam()
	err := session.Host(name)
	if err != nil {
		return "", fmt.Errorf("host jam: %w", err)
	}
	return mustEncode(session.State()), nil
}

// JamJoin enters the jam a join code or scanned QR text points to.
func (core *Core) JamJoin(code, name string) error {
	err := core.requireJam().Join(code, name)
	if err != nil {
		return fmt.Errorf("join jam: %w", err)
	}
	return nil
}

// JamJoinNearby enters a jam from the nearby list; the host has to accept first.
func (core *Core) JamJoinNearby(nearbyID, name string) error {
	err := core.requireJam().JoinNearby(nearbyID, name)
	if err != nil {
		return fmt.Errorf("join nearby jam: %w", err)
	}
	return nil
}

// JamLeave ends the jam the user hosts or has joined.
func (core *Core) JamLeave() {
	core.requireJam().Leave()
}

// JamApprove lets a waiting guest in.
func (core *Core) JamApprove(requestID string) error {
	err := core.requireJam().Approve(requestID)
	if err != nil {
		return fmt.Errorf("approve guest: %w", err)
	}
	return nil
}

// JamDecline turns a waiting guest away.
func (core *Core) JamDecline(requestID string) {
	core.requireJam().Decline(requestID)
}

// JamAdd queues tracks (JSON array) in the jam: on the host's queue for a
// host, through the host for a guest, also while the connection is down.
func (core *Core) JamAdd(tracksJSON string) error {
	var tracks []music.Track
	err := decode(tracksJSON, &tracks)
	if err != nil {
		return err
	}
	err = core.requireJam().Add(tracks)
	if err != nil {
		return fmt.Errorf("add to jam: %w", err)
	}
	return nil
}

// JamStartBrowsing looks for jams nearby; they show up in State.nearby.
func (core *Core) JamStartBrowsing() error {
	err := core.requireJam().StartBrowsing()
	if err != nil {
		return fmt.Errorf("browse jams: %w", err)
	}
	return nil
}

// JamStopBrowsing stops the search.
func (core *Core) JamStopBrowsing() {
	core.requireJam().StopBrowsing()
}

// JamReportPlayback tells the guests what the host's player does.
func (core *Core) JamReportPlayback(entryID int64, paused bool, positionSeconds float64) {
	session := core.currentJam()
	if session == nil {
		return
	}
	session.ReportPlayback(jam.PlaybackReport{EntryID: entryID, Paused: paused, PositionSeconds: positionSeconds})
}
