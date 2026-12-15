package jam

import (
	"math"
	"sync"
	"time"
)

// Thresholds of the drift correction, measured against where the audio should
// be: below ignoreError nothing happens, up to seekError the playback speed is
// nudged by at most maxNudge (the player keeps the pitch), beyond it the phone
// seeks.
const (
	ignoreError = 10 * time.Millisecond
	// settledError ends a nudge: stopping below the threshold that starts it keeps the speed from flapping.
	settledError = 4 * time.Millisecond
	seekError    = 100 * time.Millisecond
	// maxNudge is the largest speed change, 2 percent: inaudible, and fast enough to take back 100 ms in about 5 s.
	maxNudge = 0.02
	// nudgeSeconds is the time constant a nudge aims to take the error back in.
	nudgeSeconds = 2.0
	// smoothingSeconds is the time constant of the error average; the player's position jitters by a few ms.
	smoothingSeconds = 0.4
	// seekSettle is how long after a seek the position is not trusted yet.
	seekSettle = 1500 * time.Millisecond
	// seekLead is how far ahead of "now" a correcting seek aims, as a seek takes this long to land.
	seekLead = 120 * time.Millisecond
	// seekConfirmations is how many readings in a row have to be beyond seekError before the phone seeks.
	seekConfirmations = 2
	// prepareLead is how long before a scheduled jump the phone stops and positions itself.
	prepareLead = 350 * time.Millisecond
	// retryAfter is how long a load or a start waits for its effect before it is asked again.
	retryAfter = 2 * time.Second
	// pausedTolerance is how far a paused phone may be from the schedule's position.
	pausedTolerance = 30 * time.Millisecond
	// notReadyError is what a phone that cannot play yet reports as its error.
	notReadyErrorMillis = 500
)

// hostClock maps between the host's clock and this device's.
type hostClock interface {
	HostTime(local time.Duration) time.Duration
	LocalTime(host time.Duration) time.Duration
	Synced() bool
}

// identityClock is the host's own clock: no offset.
type identityClock struct{}

func (identityClock) HostTime(local time.Duration) time.Duration { return local }
func (identityClock) LocalTime(host time.Duration) time.Duration { return host }
func (identityClock) Synced() bool                               { return true }

// PartyObservation is what the app's player does right now.
type PartyObservation struct {
	// EntryID is the queue entry the player holds as its current item, 0 for none.
	EntryID int64 `json:"entryId"`
	// PreloadedEntryID is the entry queued behind the current item, 0 for none.
	PreloadedEntryID int64 `json:"preloadedEntryId"`
	// Ready is true when the current item is buffered and can play at once.
	Ready bool `json:"ready"`
	// Playing is true when the current item is playing, not just asked to.
	Playing bool `json:"playing"`
	// PositionSeconds is the position of the audio at the output, as the player reports it.
	PositionSeconds float64 `json:"positionSeconds"`
	DurationSeconds float64 `json:"durationSeconds"`
	// Held is true when the user paused this phone on purpose; it rejoins when they press play.
	Held bool `json:"held"`
}

// PartyLoad asks the app to put an entry into the player.
type PartyLoad struct {
	EntryID      int64   `json:"entryId"`
	VideoID      string  `json:"videoId"`
	StartSeconds float64 `json:"startSeconds"`
	// Append queues it behind the current item, which keeps playing, so it is buffered when needed.
	Append bool `json:"append"`
}

// PartySelect asks the app to make a loaded entry current, paused at a position.
type PartySelect struct {
	EntryID     int64   `json:"entryId"`
	SeekSeconds float64 `json:"seekSeconds"`
}

// PartyPlay asks the app to start playing, after seeking when SeekSeconds is set.
type PartyPlay struct {
	// InNanos is the time to wait from the moment of the directive; 0 means now.
	InNanos     int64    `json:"inNanos"`
	SeekSeconds *float64 `json:"seekSeconds,omitempty"`
}

// PartyPause asks the app to pause, then to seek when SeekSeconds is set.
type PartyPause struct {
	InNanos     int64    `json:"inNanos"`
	SeekSeconds *float64 `json:"seekSeconds,omitempty"`
}

// PartyDirective is what the app should do to its player. Every field is
// optional and idempotent: the app asks again every tenth of a second, and the
// controller says the same until the player has done it.
type PartyDirective struct {
	// Mode names what the phone is doing, for display: off, syncing, loading, waiting, paused, playing, nudging, seeking, held.
	Mode   string       `json:"mode"`
	Load   *PartyLoad   `json:"load,omitempty"`
	Select *PartySelect `json:"select,omitempty"`
	Play   *PartyPlay   `json:"play,omitempty"`
	Pause  *PartyPause  `json:"pause,omitempty"`
	Seek   *float64     `json:"seekSeconds,omitempty"`
	Rate   float64      `json:"rate,omitempty"`
	// EntryID, Playing and ExpectedSeconds describe the schedule in force, which the host uses to know when a song ends.
	EntryID         int64   `json:"entryId"`
	Playing         bool    `json:"playing"`
	ExpectedSeconds float64 `json:"expectedSeconds"`
	ErrorMillis     float64 `json:"errorMillis"`
}

// partyController turns the schedule and what the player does into
// directives. It owns no player: apps feed it observations and carry out what
// it answers, so the logic is the same on every platform and testable.
type partyController struct {
	clock Clock

	mutex     sync.Mutex
	hostClock hostClock
	enabled   bool
	current   *PartySchedule
	previous  *PartySchedule
	// startLead is how long before a sound is due the player has to be told to start;
	// positionBias is the extra delay after the player's position that it does not know about.
	startLead    time.Duration
	positionBias time.Duration
	tick         *PartyTick

	smoothedError float64
	lastObserved  time.Duration
	nudging       bool
	rate          float64
	beyondSeek    int
	settleUntil   time.Duration
	lastAsked     map[string]time.Duration
	reportedError float64
}

func newPartyController(clock Clock) *partyController {
	return &partyController{clock: clock, hostClock: identityClock{}, rate: 1, lastAsked: map[string]time.Duration{}}
}

// useClock sets how host time maps to local time: the estimator of a guest, or the identity for the host.
func (controller *partyController) useClock(source hostClock) {
	controller.mutex.Lock()
	defer controller.mutex.Unlock()
	controller.hostClock = source
}

// configure sets whether the party speaker is on and adopts a newer schedule.
func (controller *partyController) configure(enabled bool, schedule *PartySchedule) {
	controller.mutex.Lock()
	defer controller.mutex.Unlock()
	if !enabled {
		controller.resetLocked()
		return
	}
	controller.enabled = true
	if schedule == nil {
		return
	}
	if controller.current != nil && schedule.Sequence <= controller.current.Sequence {
		return
	}
	controller.previous = controller.current
	controller.current = schedule
	controller.beyondSeek = 0
	controller.lastAsked = map[string]time.Duration{}
}

func (controller *partyController) resetLocked() {
	controller.enabled = false
	controller.current = nil
	controller.previous = nil
	controller.nudging = false
	controller.rate = 1
	controller.beyondSeek = 0
	controller.smoothedError = 0
	controller.reportedError = 0
	controller.lastAsked = map[string]time.Duration{}
}

// reset forgets everything about a session.
func (controller *partyController) reset() {
	controller.mutex.Lock()
	defer controller.mutex.Unlock()
	controller.resetLocked()
	controller.tick = nil
}

// setOutput tells the controller about the device's audio path: hardwareMillis
// is the delay the platform reports between starting the player and sound, and
// extraMillis the delay it does not (Bluetooth, the user's offset).
func (controller *partyController) setOutput(hardwareMillis, extraMillis float64) {
	controller.mutex.Lock()
	defer controller.mutex.Unlock()
	controller.startLead = millisToDuration(hardwareMillis + extraMillis)
	controller.positionBias = millisToDuration(extraMillis)
}

func (controller *partyController) outputDelayMillis() float64 {
	controller.mutex.Lock()
	defer controller.mutex.Unlock()
	return float64(controller.startLead) / float64(time.Millisecond)
}

func (controller *partyController) setTick(tick *PartyTick) {
	controller.mutex.Lock()
	defer controller.mutex.Unlock()
	controller.tick = tick
}

func (controller *partyController) currentTick() *PartyTick {
	controller.mutex.Lock()
	defer controller.mutex.Unlock()
	return controller.tick
}

func (controller *partyController) snapshot() (bool, *PartySchedule) {
	controller.mutex.Lock()
	defer controller.mutex.Unlock()
	return controller.enabled, controller.current
}

// syncError is how far the phone's audio is from the schedule, averaged, in milliseconds.
func (controller *partyController) syncError() float64 {
	controller.mutex.Lock()
	defer controller.mutex.Unlock()
	return controller.reportedError
}

// localIn is the time from now until a host time, as a wait for the app (never negative).
func (controller *partyController) localIn(hostTime time.Duration, now time.Duration) int64 {
	wait := controller.hostClock.LocalTime(hostTime) - now
	if wait < 0 {
		return 0
	}
	return int64(wait)
}

// step answers one observation.
func (controller *partyController) step(observation PartyObservation) PartyDirective {
	controller.mutex.Lock()
	defer controller.mutex.Unlock()
	if !controller.enabled || controller.current == nil {
		return PartyDirective{Mode: "off", Rate: 1}
	}
	if !controller.hostClock.Synced() {
		return PartyDirective{Mode: "syncing"}
	}
	now := controller.clock()
	hostNow := controller.hostClock.HostTime(now)
	active, upcoming := controller.scheduleInForce(hostNow)
	directive := PartyDirective{Mode: "waiting"}
	if active != nil {
		directive.EntryID = active.EntryID
		directive.Playing = active.Playing
		directive.ExpectedSeconds = active.PositionAt(hostNow)
	}
	if observation.Held {
		directive.Mode = "held"
		controller.reportedError = 0
		return directive
	}
	if upcoming != nil && controller.prepare(&directive, upcoming, active, observation, now, hostNow) {
		return directive
	}
	if active == nil {
		return directive
	}
	controller.control(&directive, active, observation, now, hostNow)
	directive.ErrorMillis = controller.reportedError
	return directive
}

// scheduleInForce splits the schedules into the one in force at a host time
// and the one that takes effect later, if any.
func (controller *partyController) scheduleInForce(hostNow time.Duration) (active, upcoming *PartySchedule) {
	if hostNow >= controller.current.At() {
		return controller.current, nil
	}
	return controller.previous, controller.current
}

// prepare handles a schedule that takes effect soon and reports whether it decided the directive.
func (controller *partyController) prepare(directive *PartyDirective, upcoming, active *PartySchedule, observation PartyObservation, now, hostNow time.Duration) bool {
	if isSmoothContinuation(active, upcoming) {
		return false
	}
	controller.preload(directive, upcoming, active, observation, now)
	untilAt := upcoming.At() - hostNow
	if untilAt > prepareLead {
		return false
	}
	if upcoming.Playing {
		controller.prepareStart(directive, upcoming, observation, now)
		return true
	}
	controller.preparePause(directive, upcoming, observation, now)
	return true
}

// isSmoothContinuation is true when the new schedule just restates the old
// one (a re-announcement for late joiners), so the player is left alone.
func isSmoothContinuation(active, upcoming *PartySchedule) bool {
	if active == nil || active.EntryID != upcoming.EntryID || active.Playing != upcoming.Playing {
		return false
	}
	expected := active.PositionAt(upcoming.At())
	return math.Abs(expected-upcoming.PositionSeconds) < 0.005
}

// preload brings the upcoming entry into the player behind the one that plays.
func (controller *partyController) preload(directive *PartyDirective, upcoming, active *PartySchedule, observation PartyObservation, now time.Duration) {
	if upcoming.EntryID == observation.EntryID || upcoming.EntryID == observation.PreloadedEntryID {
		return
	}
	if !controller.mayAsk("load", now, retryAfter) {
		return
	}
	playingOther := active != nil && active.Playing && observation.EntryID == active.EntryID
	directive.Load = &PartyLoad{
		EntryID:      upcoming.EntryID,
		VideoID:      upcoming.VideoID,
		StartSeconds: upcoming.PositionSeconds,
		Append:       playingOther,
	}
}

// prepareStart stops the old audio, positions the player at the schedule's
// position and arms the start, so the sound begins at the scheduled moment.
func (controller *partyController) prepareStart(directive *PartyDirective, upcoming *PartySchedule, observation PartyObservation, now time.Duration) {
	directive.Mode = "scheduled"
	if observation.EntryID == upcoming.EntryID && observation.Playing {
		// The armed start already happened, a little before the schedule's moment.
		return
	}
	positioned := observation.EntryID == upcoming.EntryID && observation.Ready &&
		math.Abs(observation.PositionSeconds-upcoming.PositionSeconds) < pausedTolerance.Seconds()
	if !positioned {
		if observation.EntryID == upcoming.EntryID || observation.PreloadedEntryID == upcoming.EntryID {
			controller.askSelect(directive, upcoming, now)
		}
		return
	}
	startAt := upcoming.At() - controller.startLead
	directive.Play = &PartyPlay{InNanos: controller.localIn(startAt, now)}
	controller.noteStarted(now)
}

func (controller *partyController) askSelect(directive *PartyDirective, upcoming *PartySchedule, now time.Duration) {
	if !controller.mayAsk("select", now, 250*time.Millisecond) {
		return
	}
	directive.Select = &PartySelect{EntryID: upcoming.EntryID, SeekSeconds: upcoming.PositionSeconds}
}

// preparePause arms a scheduled pause, then puts the player on the paused position.
func (controller *partyController) preparePause(directive *PartyDirective, upcoming *PartySchedule, observation PartyObservation, now time.Duration) {
	directive.Mode = "scheduled"
	position := upcoming.PositionSeconds
	if observation.Playing {
		pauseAt := upcoming.At() - controller.startLead
		directive.Pause = &PartyPause{InNanos: controller.localIn(pauseAt, now)}
		return
	}
	if math.Abs(observation.PositionSeconds-position) > pausedTolerance.Seconds() {
		directive.Seek = &position
	}
}

// control keeps the player on the schedule in force.
func (controller *partyController) control(directive *PartyDirective, active *PartySchedule, observation PartyObservation, now, hostNow time.Duration) {
	if observation.EntryID != active.EntryID {
		controller.bringIn(directive, active, observation, now, hostNow)
		return
	}
	if !observation.Ready {
		directive.Mode = "loading"
		controller.reportedError = notReadyErrorMillis
		return
	}
	if !active.Playing {
		controller.holdPaused(directive, active, observation)
		return
	}
	if !observation.Playing {
		controller.startLate(directive, active, now, hostNow)
		return
	}
	controller.correct(directive, active, observation, now, hostNow)
}

// bringIn gets the schedule's entry into the player: from behind the current
// item when it was preloaded, or by loading it.
func (controller *partyController) bringIn(directive *PartyDirective, active *PartySchedule, observation PartyObservation, now, hostNow time.Duration) {
	directive.Mode = "loading"
	controller.reportedError = notReadyErrorMillis
	if observation.PreloadedEntryID == active.EntryID {
		// The old item outlasted the schedule; cut over to the one behind it.
		if controller.mayAsk("select", now, retryAfter) {
			seek := controller.targetAfter(active, hostNow, seekLead)
			directive.Select = &PartySelect{EntryID: active.EntryID, SeekSeconds: seek}
		}
		return
	}
	if !controller.mayAsk("load", now, retryAfter) {
		return
	}
	directive.Load = &PartyLoad{
		EntryID:      active.EntryID,
		VideoID:      active.VideoID,
		StartSeconds: math.Max(0, controller.targetAfter(active, hostNow, seekLead)),
	}
}

// holdPaused keeps a paused phone on the schedule's position.
func (controller *partyController) holdPaused(directive *PartyDirective, active *PartySchedule, observation PartyObservation) {
	directive.Mode = "paused"
	controller.reportedError = 0
	position := active.PositionSeconds
	if observation.Playing {
		directive.Pause = &PartyPause{SeekSeconds: &position}
		return
	}
	if math.Abs(observation.PositionSeconds-position) > pausedTolerance.Seconds() {
		directive.Seek = &position
	}
}

// startLate starts a phone that should be playing but is not, at the position
// the sound will have reached when it starts: a phone that joins late, or whose
// audio was not ready at the scheduled time, lands in the right place.
func (controller *partyController) startLate(directive *PartyDirective, active *PartySchedule, now, hostNow time.Duration) {
	directive.Mode = "loading"
	controller.reportedError = notReadyErrorMillis
	if !controller.mayAsk("start", now, retryAfter/2) {
		return
	}
	// The start lead already holds the extra delay that targetAfter would add.
	seek := math.Max(0, active.PositionAt(hostNow+controller.startLead+seekLead))
	directive.Play = &PartyPlay{SeekSeconds: &seek}
	controller.noteStarted(now)
}

func (controller *partyController) noteStarted(now time.Duration) {
	controller.settleUntil = now + seekSettle
	controller.smoothedError = 0
	controller.beyondSeek = 0
	controller.lastObserved = 0
}

// targetAfter is the position the player should report after a delay: the
// schedule's position then, plus the delay the player's position does not know about.
func (controller *partyController) targetAfter(active *PartySchedule, hostNow, delay time.Duration) float64 {
	return active.PositionAt(hostNow+delay) + controller.positionBias.Seconds()
}

// correct compares the player with the schedule and nudges or seeks.
func (controller *partyController) correct(directive *PartyDirective, active *PartySchedule, observation PartyObservation, now, hostNow time.Duration) {
	directive.Mode = "playing"
	if now < controller.settleUntil {
		directive.Mode = "seeking"
		return
	}
	target := controller.targetAfter(active, hostNow, 0)
	if observation.DurationSeconds > 0 && target > observation.DurationSeconds+0.5 {
		directive.Mode = "ended"
		controller.reportedError = 0
		return
	}
	controller.smooth(observation.PositionSeconds-target, now)
	controller.reportedError = math.Abs(controller.smoothedError) * 1000
	if controller.seekIfFar(directive, active, now, hostNow) {
		return
	}
	controller.nudge(directive)
}

// smooth folds a reading into the running average of the error (positive: the phone is ahead).
func (controller *partyController) smooth(reading float64, now time.Duration) {
	if controller.lastObserved == 0 {
		controller.smoothedError = reading
		controller.lastObserved = now
		return
	}
	elapsed := (now - controller.lastObserved).Seconds()
	controller.lastObserved = now
	weight := 1 - math.Exp(-elapsed/smoothingSeconds)
	controller.smoothedError += weight * (reading - controller.smoothedError)
}

// seekIfFar re-seeks a phone that is beyond the nudge range for a few readings in a row.
func (controller *partyController) seekIfFar(directive *PartyDirective, active *PartySchedule, now, hostNow time.Duration) bool {
	if math.Abs(controller.smoothedError) <= seekError.Seconds() {
		controller.beyondSeek = 0
		return false
	}
	controller.beyondSeek++
	if controller.beyondSeek < seekConfirmations {
		return false
	}
	seek := math.Max(0, controller.targetAfter(active, hostNow, seekLead))
	directive.Seek = &seek
	directive.Mode = "seeking"
	controller.noteStarted(now)
	if controller.rate != 1 {
		controller.rate = 1
		controller.nudging = false
		directive.Rate = 1
	}
	return true
}

// nudge adjusts the speed so the error fades out in about nudgeSeconds.
func (controller *partyController) nudge(directive *PartyDirective) {
	size := math.Abs(controller.smoothedError)
	if !controller.nudging && size < ignoreError.Seconds() {
		return
	}
	if controller.nudging && size < settledError.Seconds() {
		controller.nudging = false
		controller.rate = 1
		directive.Rate = 1
		return
	}
	controller.nudging = true
	directive.Mode = "nudging"
	correction := math.Max(-maxNudge, math.Min(maxNudge, controller.smoothedError/nudgeSeconds))
	wanted := 1 - correction
	if math.Abs(wanted-controller.rate) < 0.0005 {
		return
	}
	controller.rate = wanted
	directive.Rate = wanted
}

// mayAsk limits how often the same request is repeated while it is being carried out.
func (controller *partyController) mayAsk(kind string, now, interval time.Duration) bool {
	last, asked := controller.lastAsked[kind]
	if asked && now-last < interval {
		return false
	}
	controller.lastAsked[kind] = now
	return true
}

func millisToDuration(millis float64) time.Duration {
	return time.Duration(millis * float64(time.Millisecond))
}
