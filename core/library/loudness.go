package library

import (
	"context"
	"time"
)

// loudnessTTL is long because a track's measured loudness does not change.
const loudnessTTL = 365 * 24 * time.Hour

func loudnessKey(videoID string) string {
	return "loudness:" + videoID
}

// RememberLoudness stores YouTube's measured loudness of a track in LUFS. It
// lets playback normalise a downloaded track without the network.
func (library *Library) RememberLoudness(ctx context.Context, videoID string, lufs float64) error {
	return library.CachePut(ctx, loudnessKey(videoID), lufs, loudnessTTL)
}

// RecallLoudness returns the loudness stored by RememberLoudness.
func (library *Library) RecallLoudness(ctx context.Context, videoID string) (lufs float64, found bool, err error) {
	found, err = library.CacheGet(ctx, loudnessKey(videoID), &lufs)
	return lufs, found, err
}
