package jam

import (
	"context"
	"time"
)

// SetParty turns the party speaker on or off for the whole jam. Host only.
// While it is on, every phone plays what the host schedules, and the host's
// ordinary playback reports are not what guests follow.
func (jam *Jam) SetParty(enabled bool) error {
	host := jam.currentHost()
	if host == nil {
		return ErrNotHostingParty
	}
	host.setParty(enabled)
	return nil
}

// PartyPlay schedules an entry from a position: all phones start it together
// a short lead from now. Host only.
func (jam *Jam) PartyPlay(request PartyPlayRequest) error {
	host := jam.currentHost()
	if host == nil {
		return ErrNotHostingParty
	}
	return host.schedulePlay(request)
}

// PartyPause schedules a pause on every phone at the position the song has by then. Host only.
func (jam *Jam) PartyPause() error {
	host := jam.currentHost()
	if host == nil {
		return ErrNotHostingParty
	}
	return host.pauseParty()
}

// PartyResume schedules the paused song to play again on every phone. Host only.
func (jam *Jam) PartyResume() error {
	host := jam.currentHost()
	if host == nil {
		return ErrNotHostingParty
	}
	return host.resumeParty()
}

// PartySeek schedules a jump to a position of the current song on every phone. Host only.
func (jam *Jam) PartySeek(positionSeconds float64) error {
	host := jam.currentHost()
	if host == nil {
		return ErrNotHostingParty
	}
	return host.seekParty(positionSeconds)
}

// PartyStep takes what this phone's player does and answers what it should do
// to stay on the schedule. Apps call it every tenth of a second or so.
func (jam *Jam) PartyStep(observation PartyObservation) PartyDirective {
	return jam.party.step(observation)
}

// PartySetOutput tells the jam about this phone's audio path: the delay the
// platform reports from starting the player to sound (hardwareMillis), and the
// delay it does not know about, such as Bluetooth or the user's own offset
// (extraMillis, negative when the phone should sound earlier).
func (jam *Jam) PartySetOutput(hardwareMillis, extraMillis float64) {
	jam.party.setOutput(hardwareMillis, extraMillis)
}

// PartyAudioSource says where to fetch a song's audio for the party speaker:
// the phone's own resolver when it would pick the host's file, the host's file
// otherwise. A host always plays its own.
func (jam *Jam) PartyAudioSource(ctx context.Context, videoID string) PartyAudioSource {
	jam.mutex.Lock()
	guest := jam.guest
	jam.mutex.Unlock()
	if guest == nil {
		return PartyAudioSource{}
	}
	return guest.audioSource(ctx, videoID)
}

// RequestTick starts a tick test: every phone plays a few clicks at the same
// scheduled moments, so that people can line phones up by ear. Anyone in the
// jam may ask; the host sets the time.
func (jam *Jam) RequestTick() error {
	jam.mutex.Lock()
	host, guest := jam.host, jam.guest
	jam.mutex.Unlock()
	if host != nil {
		host.requestTick()
		return nil
	}
	if guest == nil {
		return ErrNotInJam
	}
	return guest.requestTick()
}

func (guest *guestSession) requestTick() error {
	guest.mutex.Lock()
	outgoing := guest.outgoing
	connected := guest.status == StatusConnected
	guest.mutex.Unlock()
	if !connected || outgoing == nil {
		return ErrNotInJam
	}
	outgoing.send(wireMessage{Type: wireTickRequest})
	return nil
}

// PartyUntil is the time from now until a host time, for the app to wait; zero when it has passed.
func (jam *Jam) PartyUntil(hostNanos int64) time.Duration {
	jam.mutex.Lock()
	guest := jam.guest
	jam.mutex.Unlock()
	hostTime := time.Duration(hostNanos)
	now := jam.config.clock()
	if guest == nil {
		return max(0, hostTime-now)
	}
	return max(0, guest.estimator.LocalTime(hostTime)-now)
}

// partyState is the party speaker as State shows it.
func (jam *Jam) partyState(host *hostSession, guest *guestSession) PartyState {
	enabled, schedule := jam.party.snapshot()
	state := PartyState{
		Enabled:           enabled,
		Schedule:          schedule,
		ActionLeadMillis:  int(jam.config.partyActionLead / time.Millisecond),
		EntryLeadMillis:   int(jam.config.partyEntryLead / time.Millisecond),
		OutputDelayMillis: jam.party.outputDelayMillis(),
		Tick:              jam.party.currentTick(),
		Clock:             ClockStatus{Synced: true},
		Sync:              MemberSync{Synced: true, Quality: 1},
	}
	if guest != nil && host == nil {
		state.Clock = guest.clockStatus()
		state.Sync = guest.syncReport()
	}
	return state
}
