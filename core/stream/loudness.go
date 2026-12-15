package stream

import (
	"context"
	"math"
	"time"
)

const (
	// TargetLoudnessLUFS is where normalisation aims. It is YouTube's own
	// reference (`loudnessTargetLkfs` in the player response), so a track the
	// official player leaves alone is left alone here too.
	TargetLoudnessLUFS = -14.0

	// MaxBoostDecibels caps how much a quiet track is raised: more would
	// clip the peaks of a master measured without them.
	MaxBoostDecibels = 6.0

	// MaxCutDecibels caps how much a loud track is lowered, so a bad
	// measurement cannot silence a song.
	MaxCutDecibels = -20.0

	// gainLookupTimeout keeps a missing measurement from holding up a song:
	// playback goes ahead without a gain.
	gainLookupTimeout = 4 * time.Second
)

// GainDecibels is the gain that brings a track measured at trackLUFS to
// [TargetLoudnessLUFS], limited to [MaxCutDecibels, MaxBoostDecibels].
//
// YouTube's measurement is taken as an integrated loudness in LUFS, which is
// what `trackAbsoluteLoudnessLkfs` documents. A track at -16.2 LUFS gets
// +2.2 dB, a track at -8.3 LUFS gets -5.7 dB.
func GainDecibels(trackLUFS float64) float64 {
	gain := TargetLoudnessLUFS - trackLUFS
	return math.Max(MaxCutDecibels, math.Min(MaxBoostDecibels, gain))
}

// LoudnessMemory keeps measured loudness between sessions, so a downloaded
// track is normalised offline and a track played before needs no new lookup.
type LoudnessMemory interface {
	RememberLoudness(ctx context.Context, videoID string, lufs float64) error
	RecallLoudness(ctx context.Context, videoID string) (lufs float64, found bool, err error)
}

// UseLoudnessMemory makes the resolver write down the loudness of every track
// it resolves and read it back in [Resolver.NormalizationGain].
func (resolver *Resolver) UseLoudnessMemory(memory LoudnessMemory) {
	resolver.cacheMutex.Lock()
	defer resolver.cacheMutex.Unlock()
	resolver.loudnessMemory = memory
}

func (resolver *Resolver) memory() LoudnessMemory {
	resolver.cacheMutex.Lock()
	defer resolver.cacheMutex.Unlock()
	return resolver.loudnessMemory
}

func (resolver *Resolver) rememberLoudness(ctx context.Context, stream Stream) {
	memory := resolver.memory()
	if memory == nil || !stream.Loudness.Known {
		return
	}
	// Losing the note only costs a lookup later.
	_ = memory.RememberLoudness(ctx, stream.VideoID, stream.Loudness.LUFS)
}

// NormalizationGain returns the gain in decibels that evens out videoID, or 0
// when its loudness is unknown. It reads the remembered loudness first and
// only resolves the stream (which the player needs next anyway) without one.
func (resolver *Resolver) NormalizationGain(ctx context.Context, videoID string) float64 {
	ctx, cancel := context.WithTimeout(ctx, gainLookupTimeout)
	defer cancel()

	lufs, found := resolver.recalledLoudness(ctx, videoID)
	if found {
		return GainDecibels(lufs)
	}
	resolved, err := resolver.Resolve(ctx, videoID)
	if err != nil || !resolved.Loudness.Known {
		return 0
	}
	return GainDecibels(resolved.Loudness.LUFS)
}

func (resolver *Resolver) recalledLoudness(ctx context.Context, videoID string) (float64, bool) {
	memory := resolver.memory()
	if memory == nil {
		return 0, false
	}
	lufs, found, err := memory.RecallLoudness(ctx, videoID)
	if err != nil {
		return 0, false
	}
	return lufs, found
}
