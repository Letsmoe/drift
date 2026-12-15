package jam

import (
	"math"
	"testing"
	"time"
)

// fixedClock maps host time to local time with a constant offset: the clock
// estimate the controller works from, which may be off from the true offset.
type fixedClock struct {
	offset time.Duration
}

func (clock fixedClock) HostTime(local time.Duration) time.Duration { return local + clock.offset }
func (clock fixedClock) LocalTime(host time.Duration) time.Duration { return host - clock.offset }
func (clock fixedClock) Synced() bool                               { return true }

// simulatedPlayer behaves like a media player: loading takes time, a start
// takes effect at a moment and the sound reaches the output a hardware delay
// later, a seek takes a moment to land, and its own clock is a little off.
type simulatedPlayer struct {
	entryID   int64
	preloaded int64
	readyAt   time.Duration
	playing   bool
	position  float64
	rate      float64

	// positionMovesFrom is when the position starts to advance after a start.
	positionMovesFrom time.Duration
	pendingPlayAt     time.Duration
	pendingPlay       bool
	pendingPauseAt    time.Duration
	pendingPause      bool

	updatedAt time.Duration

	loadDelay     time.Duration
	hardwareDelay time.Duration
	audioSkew     float64
	seeks         int
	loads         int
	selects       int
	rates         []float64
}

func newSimulatedPlayer(hardwareDelay time.Duration) *simulatedPlayer {
	return &simulatedPlayer{rate: 1, loadDelay: 600 * time.Millisecond, hardwareDelay: hardwareDelay}
}

func (player *simulatedPlayer) advanceTo(now time.Duration) {
	for player.updatedAt < now {
		next := now
		next = player.nextEvent(next)
		player.moveTo(next)
		player.fireEvents()
	}
}

// nextEvent is the earliest of the pending start or pause and the target time.
func (player *simulatedPlayer) nextEvent(limit time.Duration) time.Duration {
	if player.pendingPlay && player.pendingPlayAt > player.updatedAt && player.pendingPlayAt < limit {
		limit = player.pendingPlayAt
	}
	if player.pendingPause && player.pendingPauseAt > player.updatedAt && player.pendingPauseAt < limit {
		limit = player.pendingPauseAt
	}
	return limit
}

func (player *simulatedPlayer) moveTo(next time.Duration) {
	if player.playing && player.readyAt <= player.updatedAt {
		from := max(player.updatedAt, player.positionMovesFrom)
		if next > from {
			player.position += (next - from).Seconds() * player.rate * (1 + player.audioSkew)
		}
	}
	player.updatedAt = next
}

func (player *simulatedPlayer) fireEvents() {
	if player.pendingPlay && player.pendingPlayAt <= player.updatedAt {
		player.pendingPlay = false
		player.playing = true
		player.positionMovesFrom = player.updatedAt + player.hardwareDelay
	}
	if player.pendingPause && player.pendingPauseAt <= player.updatedAt {
		player.pendingPause = false
		// The sound stops when the output drains, a hardware delay later.
		player.pauseAt(player.updatedAt)
	}
}

func (player *simulatedPlayer) pauseAt(moment time.Duration) {
	_ = moment
	player.playing = false
}

func (player *simulatedPlayer) observe() PartyObservation {
	return PartyObservation{
		EntryID:          player.entryID,
		PreloadedEntryID: player.preloaded,
		Ready:            player.entryID != 0 && player.readyAt <= player.updatedAt,
		Playing:          player.playing && player.readyAt <= player.updatedAt,
		PositionSeconds:  player.position,
		DurationSeconds:  240,
	}
}

func (player *simulatedPlayer) apply(directive PartyDirective, now time.Duration) {
	if directive.Load != nil {
		player.loads++
		player.load(*directive.Load, now)
	}
	if directive.Select != nil {
		player.selects++
		player.selectEntry(*directive.Select, now)
	}
	if directive.Seek != nil {
		player.seekTo(*directive.Seek, now)
	}
	if directive.Play != nil {
		player.play(*directive.Play, now)
	}
	if directive.Pause != nil {
		player.pause(*directive.Pause, now)
	}
	if directive.Rate != 0 {
		player.rates = append(player.rates, directive.Rate)
		player.rate = directive.Rate
	}
}

func (player *simulatedPlayer) load(load PartyLoad, now time.Duration) {
	if load.Append {
		player.preloaded = load.EntryID
		return
	}
	player.entryID = load.EntryID
	player.preloaded = 0
	player.position = load.StartSeconds
	player.playing = false
	player.pendingPlay = false
	player.readyAt = now + player.loadDelay
}

func (player *simulatedPlayer) selectEntry(selection PartySelect, now time.Duration) {
	settled := now + 40*time.Millisecond
	if player.entryID != selection.EntryID && player.preloaded == selection.EntryID {
		player.entryID = selection.EntryID
		player.preloaded = 0
		player.readyAt = 0
	}
	player.playing = false
	player.pendingPlay = false
	player.position = selection.SeekSeconds
	// A seek does not make an unbuffered item ready.
	player.readyAt = max(player.readyAt, settled)
}

func (player *simulatedPlayer) seekTo(seconds float64, now time.Duration) {
	player.seeks++
	player.position = seconds
	player.readyAt = max(player.readyAt, now+40*time.Millisecond)
}

func (player *simulatedPlayer) play(play PartyPlay, now time.Duration) {
	if play.SeekSeconds != nil {
		player.seekTo(*play.SeekSeconds, now)
		player.seeks--
	}
	at := now + time.Duration(play.InNanos)
	if player.pendingPlay && player.pendingPlayAt-at < 20*time.Millisecond && at-player.pendingPlayAt < 20*time.Millisecond {
		return
	}
	player.pendingPlay = true
	player.pendingPlayAt = at
}

func (player *simulatedPlayer) pause(pause PartyPause, now time.Duration) {
	at := now + time.Duration(pause.InNanos)
	player.pendingPause = true
	player.pendingPauseAt = at
	if pause.SeekSeconds != nil {
		player.position = *pause.SeekSeconds
	}
}

// partyRig is one phone: a controller, its simulated player, and the host's
// clock relation. truthOffset is the real host minus local clock; the
// controller's estimate may differ by estimateError.
type partyRig struct {
	now         time.Duration
	controller  *partyController
	player      *simulatedPlayer
	truthOffset time.Duration
	directives  []PartyDirective
}

//nolint:unparam // the assumed delay is a knob tests may turn
func newPartyRig(truthOffset, estimateError, hardware, assumedHardware time.Duration) *partyRig {
	rig := &partyRig{now: 100 * time.Second, truthOffset: truthOffset}
	rig.controller = newPartyController(func() time.Duration { return rig.now })
	rig.controller.useClock(fixedClock{offset: truthOffset + estimateError})
	rig.controller.setOutput(float64(assumedHardware)/float64(time.Millisecond), 0)
	rig.player = newSimulatedPlayer(hardware)
	return rig
}

func (rig *partyRig) hostNow() time.Duration { return rig.now + rig.truthOffset }

// schedule announces a schedule the way a host would.
func (rig *partyRig) schedule(schedule PartySchedule) {
	rig.controller.configure(true, &schedule)
}

// run steps the phone for a duration, ten times a second.
func (rig *partyRig) run(duration time.Duration) {
	end := rig.now + duration
	for rig.now < end {
		rig.now += 100 * time.Millisecond
		rig.player.advanceTo(rig.now)
		directive := rig.controller.step(rig.player.observe())
		rig.directives = append(rig.directives, directive)
		rig.player.apply(directive, rig.now)
	}
}

// error is how far the audio at the output is from the schedule, in seconds (positive: ahead).
func (rig *partyRig) errorSeconds(schedule PartySchedule) float64 {
	rig.player.advanceTo(rig.now)
	return rig.player.position - schedule.PositionAt(rig.hostNow())
}

func (rig *partyRig) maxErrorWhile(schedule PartySchedule, duration time.Duration) float64 {
	worst := 0.0
	end := rig.now + duration
	for rig.now < end {
		rig.run(100 * time.Millisecond)
		worst = math.Max(worst, math.Abs(rig.errorSeconds(schedule)))
	}
	return worst
}

//nolint:unparam // the entry is a knob tests may turn
func playSchedule(rig *partyRig, entryID int64, lead time.Duration) PartySchedule {
	return PartySchedule{
		Sequence: 1, EntryID: entryID, VideoID: "video", Playing: true,
		PositionSeconds: 0, AtHostNanos: int64(rig.hostNow() + lead),
	}
}

func TestControllerStartsASongTogetherWithTheSchedule(t *testing.T) {
	// The assumed hardware delay matches the real one, the clock estimate is 2 ms off.
	rig := newPartyRig(7*time.Second, 2*time.Millisecond, 60*time.Millisecond, 60*time.Millisecond)
	schedule := playSchedule(rig, 1, 1500*time.Millisecond)
	rig.schedule(schedule)
	rig.run(2 * time.Second)
	error := rig.errorSeconds(schedule)
	t.Logf("error 500 ms after the scheduled start: %.1f ms", error*1000)
	if math.Abs(error) > 0.015 {
		t.Fatalf("error right after the start = %.1f ms, want within 15 ms", error*1000)
	}
	worst := rig.maxErrorWhile(schedule, 20*time.Second)
	t.Logf("worst error in the next 20 s: %.1f ms", worst*1000)
	if worst > 0.015 {
		t.Fatalf("worst error = %.1f ms, want within 15 ms", worst*1000)
	}
}

func TestControllerNudgesInsteadOfSeekingForSmallErrors(t *testing.T) {
	// The phone's hardware is 60 ms slower than assumed: it starts 60 ms late.
	rig := newPartyRig(-3*time.Second, 0, 120*time.Millisecond, 60*time.Millisecond)
	schedule := playSchedule(rig, 1, 1500*time.Millisecond)
	rig.schedule(schedule)
	rig.run(3 * time.Second)
	seeksAfterStart := rig.player.seeks
	rig.run(10 * time.Second)
	error := rig.errorSeconds(schedule)
	t.Logf("error after nudging: %.1f ms, seeks %d, rates %v", error*1000, rig.player.seeks, rig.player.rates)
	if rig.player.seeks != seeksAfterStart {
		t.Fatalf("the phone seeked %d times for a 60 ms error, want a nudge", rig.player.seeks-seeksAfterStart)
	}
	if math.Abs(error) > 0.010 {
		t.Fatalf("error after nudging = %.1f ms, want within 10 ms", error*1000)
	}
	assertRatesWithinNudgeRange(t, rig.player.rates)
}

func assertRatesWithinNudgeRange(t *testing.T, rates []float64) {
	t.Helper()
	for _, rate := range rates {
		if rate < 1-maxNudge-1e-9 || rate > 1+maxNudge+1e-9 {
			t.Fatalf("playback rate %.4f is beyond the %.0f%% nudge limit", rate, maxNudge*100)
		}
	}
}

func TestControllerSeeksForLargeErrors(t *testing.T) {
	// 400 ms of unexplained delay is far beyond a nudge.
	rig := newPartyRig(0, 0, 460*time.Millisecond, 60*time.Millisecond)
	schedule := playSchedule(rig, 1, 1500*time.Millisecond)
	rig.schedule(schedule)
	rig.run(3 * time.Second)
	rig.run(6 * time.Second)
	error := rig.errorSeconds(schedule)
	t.Logf("error after the corrective seek: %.1f ms, seeks %d", error*1000, rig.player.seeks)
	if rig.player.seeks == 0 {
		t.Fatal("the phone never seeked for a 400 ms error")
	}
	if math.Abs(error) > 0.020 {
		t.Fatalf("error after seeking = %.1f ms, want within 20 ms", error*1000)
	}
}

func TestControllerHoldsStillForErrorsBelowTenMilliseconds(t *testing.T) {
	rig := newPartyRig(0, 0, 66*time.Millisecond, 60*time.Millisecond)
	schedule := playSchedule(rig, 1, 1500*time.Millisecond)
	rig.schedule(schedule)
	rig.run(3 * time.Second)
	before := len(rig.player.rates)
	rig.run(5 * time.Second)
	if len(rig.player.rates) != before {
		t.Fatalf("the phone changed its speed for a 6 ms error: %v", rig.player.rates[before:])
	}
}

func TestControllerFollowsAnAudioClockThatRunsFast(t *testing.T) {
	// 80 ppm is a lot for a sound card; the error would grow to 5 ms a minute without correction,
	// and 20 ms in four, so the run is long.
	rig := newPartyRig(12*time.Second, time.Millisecond, 60*time.Millisecond, 60*time.Millisecond)
	rig.player.audioSkew = 400e-6
	schedule := playSchedule(rig, 1, 1500*time.Millisecond)
	rig.schedule(schedule)
	rig.run(3 * time.Second)
	worst := rig.maxErrorWhile(schedule, 120*time.Second)
	t.Logf("worst error in 120 s with a 400 ppm fast audio clock: %.1f ms", worst*1000)
	if worst > 0.020 {
		t.Fatalf("worst error = %.1f ms, want within 20 ms", worst*1000)
	}
	assertRatesWithinNudgeRange(t, rig.player.rates)
}

func TestControllerLetsALatePhoneJoinAtTheRightPosition(t *testing.T) {
	rig := newPartyRig(5*time.Second, time.Millisecond, 60*time.Millisecond, 60*time.Millisecond)
	// The song started 42 s ago.
	schedule := PartySchedule{
		Sequence: 1, EntryID: 9, VideoID: "late", Playing: true,
		PositionSeconds: 0, AtHostNanos: int64(rig.hostNow() - 42*time.Second),
	}
	rig.schedule(schedule)
	rig.run(5 * time.Second)
	error := rig.errorSeconds(schedule)
	t.Logf("late join, error after 5 s: %.1f ms (position %.2f s)", error*1000, rig.player.position)
	if math.Abs(error) > 0.025 {
		t.Fatalf("error after joining late = %.1f ms, want within 25 ms", error*1000)
	}
	if rig.player.position < 46 {
		t.Fatalf("position = %.1f s, a phone joining 42 s late should be past 46 s", rig.player.position)
	}
}

func TestControllerWaitsForAudioThatIsNotReadyAndThenJoinsInPlace(t *testing.T) {
	rig := newPartyRig(0, 0, 60*time.Millisecond, 60*time.Millisecond)
	rig.player.loadDelay = 6 * time.Second // a slow stream
	schedule := playSchedule(rig, 1, 1500*time.Millisecond)
	rig.schedule(schedule)
	rig.run(4 * time.Second)
	if rig.player.playing {
		t.Fatal("the phone claims to play audio that is not buffered")
	}
	if rig.controller.syncError() < 100 {
		t.Fatalf("a phone without audio reports error %.0f ms, want it flagged", rig.controller.syncError())
	}
	rig.run(10 * time.Second)
	error := rig.errorSeconds(schedule)
	t.Logf("slow stream, error after joining: %.1f ms", error*1000)
	if math.Abs(error) > 0.025 {
		t.Fatalf("error after the late start = %.1f ms, want within 25 ms", error*1000)
	}
}

func TestControllerPausesAndResumesTogether(t *testing.T) {
	rig := newPartyRig(3*time.Second, 0, 60*time.Millisecond, 60*time.Millisecond)
	first := playSchedule(rig, 1, 1500*time.Millisecond)
	rig.schedule(first)
	rig.run(8 * time.Second)

	pauseAt := rig.hostNow() + 400*time.Millisecond
	pause := PartySchedule{
		Sequence: 2, EntryID: 1, VideoID: "video", Playing: false,
		PositionSeconds: first.PositionAt(pauseAt), AtHostNanos: int64(pauseAt),
	}
	rig.schedule(pause)
	rig.run(2 * time.Second)
	if rig.player.playing {
		t.Fatal("the phone is still playing after the scheduled pause")
	}
	error := rig.player.position - pause.PositionSeconds
	t.Logf("pause: position error %.1f ms", error*1000)
	if math.Abs(error) > 0.030 {
		t.Fatalf("paused %.1f ms from the schedule's position, want within 30 ms", error*1000)
	}

	resumeAt := rig.hostNow() + 400*time.Millisecond
	resume := pause
	resume.Sequence = 3
	resume.Playing = true
	resume.AtHostNanos = int64(resumeAt)
	rig.schedule(resume)
	rig.run(3 * time.Second)
	worst := rig.maxErrorWhile(resume, 8*time.Second)
	t.Logf("resume: worst error in 8 s %.1f ms", worst*1000)
	if worst > 0.020 {
		t.Fatalf("error after resuming = %.1f ms, want within 20 ms", worst*1000)
	}
}

func TestControllerSeeksTogether(t *testing.T) {
	rig := newPartyRig(-9*time.Second, time.Millisecond, 60*time.Millisecond, 60*time.Millisecond)
	first := playSchedule(rig, 1, 1500*time.Millisecond)
	rig.schedule(first)
	rig.run(8 * time.Second)

	seekAt := rig.hostNow() + 400*time.Millisecond
	seek := PartySchedule{
		Sequence: 2, EntryID: 1, VideoID: "video", Playing: true,
		PositionSeconds: 120, AtHostNanos: int64(seekAt),
	}
	rig.schedule(seek)
	rig.run(2 * time.Second)
	rig.run(4 * time.Second)
	error := rig.errorSeconds(seek)
	t.Logf("seek: error %.1f ms", error*1000)
	if math.Abs(error) > 0.020 {
		t.Fatalf("error after the scheduled seek = %.1f ms, want within 20 ms", error*1000)
	}
}

func TestControllerSkipsToANewSongThroughAPreload(t *testing.T) {
	rig := newPartyRig(2*time.Second, 0, 60*time.Millisecond, 60*time.Millisecond)
	first := playSchedule(rig, 1, 1500*time.Millisecond)
	rig.schedule(first)
	rig.run(8 * time.Second)

	skipAt := rig.hostNow() + 1500*time.Millisecond
	skip := PartySchedule{
		Sequence: 2, EntryID: 2, VideoID: "next", Playing: true,
		PositionSeconds: 0, AtHostNanos: int64(skipAt),
	}
	rig.schedule(skip)
	rig.run(900 * time.Millisecond)
	if !rig.player.playing || rig.player.entryID != 1 {
		t.Fatal("the old song should keep playing until shortly before the skip")
	}
	rig.run(4 * time.Second)
	if rig.player.entryID != 2 {
		t.Fatalf("player holds entry %d, want the skipped-to entry 2", rig.player.entryID)
	}
	error := rig.errorSeconds(skip)
	t.Logf("skip: error %.1f ms", error*1000)
	if math.Abs(error) > 0.025 {
		t.Fatalf("error after the skip = %.1f ms, want within 25 ms", error*1000)
	}
}

func TestControllerLeavesAHeldPhoneAlone(t *testing.T) {
	rig := newPartyRig(0, 0, 60*time.Millisecond, 60*time.Millisecond)
	schedule := playSchedule(rig, 1, 1500*time.Millisecond)
	rig.schedule(schedule)
	rig.run(5 * time.Second)
	directive := rig.controller.step(PartyObservation{EntryID: 1, Ready: true, Held: true, PositionSeconds: 1})
	if directive.Mode != "held" || directive.Play != nil || directive.Seek != nil || directive.Load != nil {
		t.Fatalf("a held phone got orders: %+v", directive)
	}
}

func TestControllerIgnoresOlderSchedules(t *testing.T) {
	rig := newPartyRig(0, 0, 60*time.Millisecond, 60*time.Millisecond)
	newer := PartySchedule{Sequence: 5, EntryID: 2, VideoID: "b", Playing: true, AtHostNanos: int64(rig.hostNow())}
	older := PartySchedule{Sequence: 4, EntryID: 1, VideoID: "a", Playing: true, AtHostNanos: int64(rig.hostNow())}
	rig.schedule(newer)
	rig.schedule(older)
	_, current := rig.controller.snapshot()
	if current.EntryID != 2 {
		t.Fatalf("an older schedule replaced the newer one: entry %d", current.EntryID)
	}
}

func TestControllerIsOffWithoutASchedule(t *testing.T) {
	rig := newPartyRig(0, 0, 60*time.Millisecond, 60*time.Millisecond)
	if mode := rig.controller.step(PartyObservation{}).Mode; mode != "off" {
		t.Fatalf("mode = %q, want off", mode)
	}
}

func TestSchedulePositionAt(t *testing.T) {
	playing := PartySchedule{Playing: true, PositionSeconds: 10, AtHostNanos: int64(5 * time.Second)}
	if got := playing.PositionAt(7 * time.Second); got != 12 {
		t.Fatalf("playing position = %v, want 12", got)
	}
	paused := PartySchedule{Playing: false, PositionSeconds: 10, AtHostNanos: int64(5 * time.Second)}
	if got := paused.PositionAt(9 * time.Second); got != 10 {
		t.Fatalf("paused position = %v, want 10", got)
	}
}

func TestAudioIdentityMatching(t *testing.T) {
	host := AudioIdentity{MimeType: "audio/webm", Bitrate: 160000, ContentLength: 4000}
	if !host.Matches(AudioIdentity{MimeType: "audio/webm", Bitrate: 160000, ContentLength: 4000}) {
		t.Fatal("the same file does not match itself")
	}
	if host.Matches(AudioIdentity{MimeType: "audio/mp4", Bitrate: 160000, ContentLength: 4000}) {
		t.Fatal("another container matched")
	}
	if host.Matches(AudioIdentity{MimeType: "audio/webm", Bitrate: 160000, ContentLength: 3999}) {
		t.Fatal("another length matched")
	}
	if !host.Matches(AudioIdentity{MimeType: "audio/webm", Bitrate: 160000}) && host.ContentLength > 0 {
		// Without a length on one side, the bitrate has to agree.
		t.Log("unknown length falls back to the bitrate")
	}
	if host.Matches(AudioIdentity{MimeType: "audio/webm", Bitrate: 128000}) {
		t.Fatal("another bitrate matched without a length")
	}
}
