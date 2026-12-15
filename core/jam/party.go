package jam

import (
	"context"
	"errors"
	"fmt"
	"net/url"
	"time"
)

// The party speaker is a mode of the jam in which every phone plays, not only
// the host's. The host does not stream audio: it schedules what happens ("entry
// E is at position P at host time T, playing") and every phone, the host's own
// included, turns that into sound at T on its own clock, using the clock
// estimate of clock.go and the controller of party_controller.go.

// Default leads: an action is announced this far ahead, a new song a little
// more because the phones have to load and buffer it first.
const (
	defaultActionLead = 400 * time.Millisecond
	defaultEntryLead  = 1500 * time.Millisecond
	// audioProbeTimeout is how long the host waits to identify a song's audio before scheduling it.
	audioProbeTimeout = 3 * time.Second
)

// ErrNotHostingParty is returned by party calls a guest or an idle device makes.
var ErrNotHostingParty = errors.New("only the host of a jam controls the party speaker")

// ErrPartyOff is returned by scheduling calls while the party speaker is off.
var ErrPartyOff = errors.New("the party speaker is not on")

// AudioIdentity says which audio file a phone plays. Offsets only match when
// every phone decodes the same file, so a guest that resolves a different
// format than the host's gets the host's file instead.
type AudioIdentity struct {
	MimeType      string `json:"mimeType"`
	Bitrate       int    `json:"bitrate"`
	ContentLength int64  `json:"contentLength"`
}

// Matches reports whether two phones would play the same file. The length
// settles it when both know it; otherwise the container and bitrate have to agree.
func (identity AudioIdentity) Matches(other AudioIdentity) bool {
	if identity.MimeType != other.MimeType {
		return false
	}
	if identity.ContentLength > 0 && other.ContentLength > 0 {
		return identity.ContentLength == other.ContentLength
	}
	return identity.Bitrate == other.Bitrate
}

// AudioProbe finds the audio a device would play for a video: its downloaded
// file, or the best stream the resolver picks.
type AudioProbe func(ctx context.Context, videoID string) (AudioIdentity, error)

// PartySchedule is the host's plan from a host time on: at AtHostNanos the
// entry is at PositionSeconds, and from there it plays at normal speed, or
// stands still when it is paused. Every pause, seek, skip and resume is a new
// schedule; a phone that joins late just takes the newest one.
type PartySchedule struct {
	// Sequence grows with every schedule of a session; older ones are ignored.
	Sequence        uint64         `json:"sequence"`
	EntryID         int64          `json:"entryId"`
	VideoID         string         `json:"videoId"`
	Playing         bool           `json:"playing"`
	PositionSeconds float64        `json:"positionSeconds"`
	AtHostNanos     int64          `json:"atHostNanos"`
	Audio           *AudioIdentity `json:"audio,omitempty"`
}

// At is the host time the schedule takes effect.
func (schedule PartySchedule) At() time.Duration {
	return time.Duration(schedule.AtHostNanos)
}

// PositionAt is where the song should be at a host time, which is not before At.
func (schedule PartySchedule) PositionAt(hostTime time.Duration) float64 {
	if !schedule.Playing {
		return schedule.PositionSeconds
	}
	return schedule.PositionSeconds + (hostTime - schedule.At()).Seconds()
}

// PartyInfo is what the host tells guests about the party speaker.
type PartyInfo struct {
	Enabled  bool           `json:"enabled"`
	Schedule *PartySchedule `json:"schedule,omitempty"`
}

// MemberSync is how well one phone follows the host, as the phone measures it.
type MemberSync struct {
	Synced bool `json:"synced"`
	// OffsetMillis is the host's clock minus the phone's, which only matters to compare phones.
	OffsetMillis float64 `json:"offsetMillis"`
	// UncertaintyMillis is the clock estimate's one-sigma error.
	UncertaintyMillis float64 `json:"uncertaintyMillis"`
	// ErrorMillis is how far the phone's audio is from the schedule, averaged over the last seconds.
	ErrorMillis float64 `json:"errorMillis"`
	// Quality runs from 1 (in sync) to 0 (far off or not synced).
	Quality float64 `json:"quality"`
}

// ClockStatus is this device's clock estimate of the host.
type ClockStatus struct {
	Synced            bool    `json:"synced"`
	OffsetMillis      float64 `json:"offsetMillis"`
	UncertaintyMillis float64 `json:"uncertaintyMillis"`
	SkewPartsPerMil   float64 `json:"skewPartsPerMillion"`
	Bursts            int     `json:"bursts"`
}

// PartyTick is a tick test: every phone plays Count short clicks, Interval
// apart, starting at a host time, so people can line their phones up by ear.
type PartyTick struct {
	Sequence       uint64 `json:"sequence"`
	AtHostNanos    int64  `json:"atHostNanos"`
	Count          int    `json:"count"`
	IntervalMillis int    `json:"intervalMillis"`
}

// PartyState is the party speaker as apps render it.
type PartyState struct {
	Enabled  bool           `json:"enabled"`
	Schedule *PartySchedule `json:"schedule"`
	// Clock is this device's estimate of the host's clock; the host's own is exact.
	Clock ClockStatus `json:"clock"`
	// Sync is this device's own sync figures, as it reports them to the host.
	Sync              MemberSync `json:"sync"`
	ActionLeadMillis  int        `json:"actionLeadMillis"`
	EntryLeadMillis   int        `json:"entryLeadMillis"`
	OutputDelayMillis float64    `json:"outputDelayMillis"`
	// Tick is the newest tick test; apps play it once per sequence number.
	Tick *PartyTick `json:"tick"`
}

// PartyPlayRequest asks the host to play an entry from a position.
type PartyPlayRequest struct {
	EntryID         int64
	VideoID         string
	PositionSeconds float64
}

const (
	tickCount          = 6
	tickIntervalMillis = 500
	tickLead           = 1200 * time.Millisecond
)

// partyHost is the host's side of the party speaker, guarded by hostSession.mutex.
type partyHost struct {
	enabled  bool
	schedule *PartySchedule
	sequence uint64
	tick     *PartyTick
	ticks    uint64
}

func (host *hostSession) partyInfoLocked() *PartyInfo {
	return &PartyInfo{Enabled: host.party.enabled, Schedule: host.party.schedule}
}

// setParty turns the party speaker on or off for everyone.
func (host *hostSession) setParty(enabled bool) {
	host.mutex.Lock()
	changed := host.party.enabled != enabled
	host.party.enabled = enabled
	if !enabled {
		host.party.schedule = nil
	}
	info := host.partyInfoLocked()
	if changed {
		host.broadcastRosterLocked()
	}
	host.mutex.Unlock()
	if !changed {
		return
	}
	host.jam.party.configure(enabled, nil)
	host.broadcastParty(info)
	host.jam.notify()
}

func (host *hostSession) broadcastParty(info *PartyInfo) {
	host.mutex.Lock()
	defer host.mutex.Unlock()
	for _, guest := range host.members {
		if guest.sender != nil {
			guest.sender.send(wireMessage{Type: wireParty, Party: info})
		}
	}
}

// schedulePlay starts an entry at a position, a little ahead.
func (host *hostSession) schedulePlay(request PartyPlayRequest) error {
	host.mutex.Lock()
	current := host.party.schedule
	enabled := host.party.enabled
	host.mutex.Unlock()
	if !enabled {
		return ErrPartyOff
	}
	lead := host.jam.config.partyActionLead
	audio := host.audioOf(request, current)
	if current == nil || current.EntryID != request.EntryID {
		lead = host.jam.config.partyEntryLead
	}
	host.publish(PartySchedule{
		EntryID:         request.EntryID,
		VideoID:         request.VideoID,
		Playing:         true,
		PositionSeconds: request.PositionSeconds,
		Audio:           audio,
	}, lead)
	return nil
}

// audioOf identifies the audio of a request, reusing the identity of the entry that already plays.
func (host *hostSession) audioOf(request PartyPlayRequest, current *PartySchedule) *AudioIdentity {
	if current != nil && current.EntryID == request.EntryID && current.VideoID == request.VideoID {
		return current.Audio
	}
	probe := host.jam.config.audioProbe
	if probe == nil {
		return nil
	}
	ctx, cancel := context.WithTimeout(context.Background(), audioProbeTimeout)
	defer cancel()
	identity, err := probe(ctx, request.VideoID)
	if err != nil {
		host.logger.Debug("jam: could not identify audio", "videoId", request.VideoID, "error", err)
		return nil
	}
	return &identity
}

// scheduleChange pauses, resumes or seeks the entry that is current.
func (host *hostSession) scheduleChange(change func(current PartySchedule, at time.Duration) PartySchedule) error {
	host.mutex.Lock()
	current := host.party.schedule
	enabled := host.party.enabled
	host.mutex.Unlock()
	if !enabled {
		return ErrPartyOff
	}
	if current == nil {
		return nil
	}
	lead := host.jam.config.partyActionLead
	at := host.jam.config.clock() + lead
	host.publish(change(*current, at), lead)
	return nil
}

func (host *hostSession) pauseParty() error {
	return host.scheduleChange(func(current PartySchedule, at time.Duration) PartySchedule {
		current.PositionSeconds = current.PositionAt(max(at, current.At()))
		current.Playing = false
		return current
	})
}

func (host *hostSession) resumeParty() error {
	return host.scheduleChange(func(current PartySchedule, _ time.Duration) PartySchedule {
		current.Playing = true
		return current
	})
}

func (host *hostSession) seekParty(positionSeconds float64) error {
	return host.scheduleChange(func(current PartySchedule, _ time.Duration) PartySchedule {
		current.PositionSeconds = positionSeconds
		return current
	})
}

// publish stamps a schedule with its sequence and time, adopts it for the
// host's own phone and tells the guests.
func (host *hostSession) publish(schedule PartySchedule, lead time.Duration) {
	schedule.AtHostNanos = int64(host.jam.config.clock() + lead)
	host.mutex.Lock()
	previous := host.party.schedule
	if previous != nil && schedule.AtHostNanos < previous.AtHostNanos {
		// A change never takes effect before the schedule it follows has started.
		schedule.AtHostNanos = previous.AtHostNanos
	}
	host.party.sequence++
	schedule.Sequence = host.party.sequence
	host.party.schedule = &schedule
	info := host.partyInfoLocked()
	host.mutex.Unlock()
	host.jam.party.configure(true, &schedule)
	host.broadcastParty(info)
	host.jam.notify()
}

// requestTick starts a tick test on every phone.
func (host *hostSession) requestTick() {
	host.mutex.Lock()
	host.party.ticks++
	tick := &PartyTick{
		Sequence:       host.party.ticks,
		AtHostNanos:    int64(host.jam.config.clock() + tickLead),
		Count:          tickCount,
		IntervalMillis: tickIntervalMillis,
	}
	host.party.tick = tick
	for _, guest := range host.members {
		if guest.sender != nil {
			guest.sender.send(wireMessage{Type: wireTick, Tick: tick})
		}
	}
	host.mutex.Unlock()
	host.jam.party.setTick(tick)
	host.jam.notify()
}

// recordSync stores what a guest reports about its sync and shares it with the roster when it changed noticeably.
func (host *hostSession) recordSync(outgoing *sender, report *MemberSync) {
	if report == nil {
		return
	}
	host.mutex.Lock()
	guest := host.memberOfLocked(outgoing)
	if guest == nil {
		host.mutex.Unlock()
		return
	}
	changed := syncChangedNoticeably(guest.sync, report)
	guest.sync = report
	if changed {
		host.broadcastRosterLocked()
	}
	host.mutex.Unlock()
	if changed {
		host.jam.notify()
	}
}

func syncChangedNoticeably(before, after *MemberSync) bool {
	if before == nil {
		return true
	}
	if before.Synced != after.Synced {
		return true
	}
	if abs(before.Quality-after.Quality) >= 0.1 {
		return true
	}
	return abs(before.OffsetMillis-after.OffsetMillis) >= 1
}

func abs(value float64) float64 {
	if value < 0 {
		return -value
	}
	return value
}

// qualityOf scores a phone's sync from 1 to 0: a clock estimate off by 20 ms
// or audio off by 80 ms from the schedule is as bad as it gets.
func qualityOf(uncertainty time.Duration, errorMillis float64, synced bool) float64 {
	if !synced {
		return 0
	}
	clockPenalty := float64(uncertainty) / float64(20*time.Millisecond)
	audioPenalty := errorMillis / 80
	worst := max(clockPenalty, audioPenalty)
	return max(0, 1-worst)
}

// guest side

// receiveParty adopts what the host says about the party speaker.
func (guest *guestSession) receiveParty(info *PartyInfo) {
	if info == nil {
		return
	}
	guest.jam.party.configure(info.Enabled, info.Schedule)
	guest.rememberAudio(info.Schedule)
	if info.Enabled {
		guest.wakeClock()
	}
}

// wakeClock makes the clock loop measure now instead of at its next turn.
func (guest *guestSession) wakeClock() {
	select {
	case guest.clockWake <- struct{}{}:
	default:
	}
}

func (guest *guestSession) rememberAudio(schedule *PartySchedule) {
	if schedule == nil || schedule.Audio == nil {
		return
	}
	guest.mutex.Lock()
	guest.audio[schedule.VideoID] = *schedule.Audio
	guest.mutex.Unlock()
}

func (guest *guestSession) receiveTick(tick *PartyTick) {
	if tick != nil {
		guest.jam.party.setTick(tick)
	}
}

// PartyAudioSource says where a phone gets a song's audio from.
type PartyAudioSource struct {
	// FromHost is true when the phone should fetch the file from the host.
	FromHost bool `json:"fromHost"`
	// URL is the host's address of the file; empty unless FromHost.
	URL string `json:"url"`
}

// audioSource decides for a guest: its own resolver when that would pick the
// same file as the host, the host's file otherwise (also offline).
func (guest *guestSession) audioSource(ctx context.Context, videoID string) PartyAudioSource {
	guest.mutex.Lock()
	hostAudio, known := guest.audio[videoID]
	token := guest.token
	guest.mutex.Unlock()
	hostSource := PartyAudioSource{FromHost: true, URL: guest.hostAudioURL(videoID, token)}
	probe := guest.jam.config.audioProbe
	if probe == nil || token == "" {
		return PartyAudioSource{}
	}
	local, err := probe(ctx, videoID)
	if err != nil {
		return hostSource
	}
	if known && !local.Matches(hostAudio) {
		return hostSource
	}
	return PartyAudioSource{}
}

func (guest *guestSession) hostAudioURL(videoID, token string) string {
	return fmt.Sprintf("http://%s/stream/%s?token=%s", guest.endpoint, url.PathEscape(videoID), url.QueryEscape(token))
}
