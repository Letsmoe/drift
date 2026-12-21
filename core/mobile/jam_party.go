package mobile

import (
	"context"
	"fmt"
	"strings"
	"time"

	"github.com/letsmoe/drift/core/jam"
	"github.com/letsmoe/drift/core/stream"
)

// The party speaker: every phone in a jam plays what the host schedules. The
// app asks JamPartyStep every tenth of a second with what its player does and
// carries out the directive that comes back; the logic stays in core/jam.

// jamAudioProbe identifies the audio this phone would play for a video: its
// downloaded file, or the best stream the resolver picks.
func (core *Core) jamAudioProbe(ctx context.Context, videoID string) (jam.AudioIdentity, error) {
	if core.downloads != nil {
		file, found := core.downloads.AudioFile(videoID)
		if found && canOpen(file) {
			return jam.AudioIdentity{MimeType: containerOf(file.MimeType), ContentLength: file.Size}, nil
		}
	}
	// The party ignores data saver, so every phone picks from the best formats.
	resolved, err := core.resolver.ResolveBest(ctx, videoID)
	if err != nil {
		return jam.AudioIdentity{}, fmt.Errorf("resolve %s: %w", videoID, err)
	}
	return jam.AudioIdentity{
		MimeType:      containerOf(resolved.MimeType),
		Bitrate:       resolved.Bitrate,
		ContentLength: resolved.ContentLength,
	}, nil
}

// canOpen is false for a downloaded file that has gone from its storage.
func canOpen(file stream.LocalFile) bool {
	opened, err := file.Open()
	if err != nil {
		return false
	}
	_ = opened.Close()
	return true
}

// containerOf drops the codec parameters of a MIME type: `audio/webm; codecs="opus"` is `audio/webm`.
func containerOf(mimeType string) string {
	container, _, _ := strings.Cut(mimeType, ";")
	return strings.TrimSpace(container)
}

// JamSetParty turns the party speaker on or off for the jam; host only.
func (core *Core) JamSetParty(enabled bool) error {
	err := core.requireJam().SetParty(enabled)
	if err != nil {
		return fmt.Errorf("party speaker: %w", err)
	}
	return nil
}

// JamPartyPlay schedules an entry from a position on every phone; host only.
func (core *Core) JamPartyPlay(entryID int64, videoID string, positionSeconds float64) error {
	err := core.requireJam().PartyPlay(jam.PartyPlayRequest{EntryID: entryID, VideoID: videoID, PositionSeconds: positionSeconds})
	if err != nil {
		return fmt.Errorf("party play: %w", err)
	}
	return nil
}

// JamPartyPause schedules a pause on every phone; host only.
func (core *Core) JamPartyPause() error {
	err := core.requireJam().PartyPause()
	if err != nil {
		return fmt.Errorf("party pause: %w", err)
	}
	return nil
}

// JamPartyResume schedules the paused song to continue on every phone; host only.
func (core *Core) JamPartyResume() error {
	err := core.requireJam().PartyResume()
	if err != nil {
		return fmt.Errorf("party resume: %w", err)
	}
	return nil
}

// JamPartySeek schedules a jump within the song on every phone; host only.
func (core *Core) JamPartySeek(positionSeconds float64) error {
	err := core.requireJam().PartySeek(positionSeconds)
	if err != nil {
		return fmt.Errorf("party seek: %w", err)
	}
	return nil
}

// JamPartyStep takes a jam.PartyObservation as JSON (what the player does now)
// and returns a jam.PartyDirective as JSON (what it should do).
func (core *Core) JamPartyStep(observationJSON string) (string, error) {
	var observation jam.PartyObservation
	err := decode(observationJSON, &observation)
	if err != nil {
		return "", err
	}
	return mustEncode(core.requireJam().PartyStep(observation)), nil
}

// JamPartySetOutput tells the jam about this phone's audio path in
// milliseconds: the delay the platform reports from starting the player to
// sound, and the extra delay it does not know about (Bluetooth, the user's
// offset; negative to sound earlier).
func (core *Core) JamPartySetOutput(hardwareMillis, extraMillis float64) {
	core.requireJam().PartySetOutput(hardwareMillis, extraMillis)
}

// JamPartyStreamURL is where this phone plays a song from in the party
// speaker: its own stream when that is the host's file too, the host's file
// when it is not or this phone cannot resolve it.
func (core *Core) JamPartyStreamURL(videoID string) string {
	ctx, cancel := context.WithTimeout(core.ctx, 8*time.Second)
	defer cancel()
	source := core.requireJam().PartyAudioSource(ctx, videoID)
	if source.FromHost {
		return source.URL
	}
	return core.streamBaseURL + stream.BestPath(videoID)
}

// JamRequestTick starts a tick test on every phone in the jam.
func (core *Core) JamRequestTick() error {
	err := core.requireJam().RequestTick()
	if err != nil {
		return fmt.Errorf("tick test: %w", err)
	}
	return nil
}

// JamPartyUntilNanos is the time from now until a host time, for a tick or
// anything else the host scheduled; 0 when it has passed.
func (core *Core) JamPartyUntilNanos(hostNanos int64) int64 {
	return int64(core.requireJam().PartyUntil(hostNanos))
}
