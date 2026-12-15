// Package preview picks the part of a track Discover plays: the catchiest
// stretch according to YouTube's "most replayed" curve, or a guess from the
// track's length when YouTube has none.
package preview

import "github.com/letsmoe/drift/core/music"

// Where a Segment's start came from.
const (
	// SourceHeatMap is the most replayed stretch of the track.
	SourceHeatMap = "heatmap"
	// SourceEstimate is a fixed share of the track's length.
	SourceEstimate = "estimate"
)

const (
	// LengthSeconds is how long a preview plays.
	LengthSeconds = 30.0
	// estimateShare is how far into the track the estimate starts.
	estimateShare = 0.3
	// estimateCapSeconds keeps the estimate from landing deep in a long track.
	estimateCapSeconds = 60.0
	// leadInSeconds is how much of the build-up before the peak is kept.
	leadInSeconds = 4.0
	// minimumHeatMapSeconds is the earliest a heat map may start a preview. The
	// first slices of the curve spike because viewers replay the intro, which
	// says nothing about the catchiest part.
	minimumHeatMapSeconds = 10.0
)

// Segment is the stretch of one track to preview.
type Segment struct {
	VideoID      string  `json:"videoId"`
	StartSeconds float64 `json:"startSeconds"`
	// LengthSeconds is how long the preview plays; shorter than LengthSeconds
	// when the track runs out first.
	LengthSeconds float64 `json:"lengthSeconds"`
	Source        string  `json:"source"`
}

// Estimate is the fallback preview of a track without a heat map: 30% into it,
// at most 60 seconds, moved back when the preview would run past the end. An
// unknown duration (0) starts at 0.
func Estimate(videoID string, durationSeconds int) Segment {
	duration := float64(durationSeconds)
	start := min(duration*estimateShare, estimateCapSeconds)
	return segmentAt(videoID, start, duration, SourceEstimate)
}

// FromHeatMap previews the window of LengthSeconds with the highest mean
// intensity, starting a few seconds early to take the run-up. It falls back to
// Estimate when the curve is empty or the track too short to have a peak.
func FromHeatMap(videoID string, durationSeconds int, markers []music.HeatMarker) Segment {
	duration := float64(durationSeconds)
	start, found := bestWindowStart(markers, duration)
	if !found {
		return Estimate(videoID, durationSeconds)
	}
	return segmentAt(videoID, start-leadInSeconds, duration, SourceHeatMap)
}

// segmentAt clamps start into the track and builds the segment.
func segmentAt(videoID string, start, duration float64, source string) Segment {
	start = ClampStart(start, duration)
	length := LengthSeconds
	if duration > 0 {
		length = min(LengthSeconds, duration-start)
	}
	return Segment{VideoID: videoID, StartSeconds: start, LengthSeconds: length, Source: source}
}

// ClampStart keeps a preview of LengthSeconds inside a track of the given
// duration: never before 0, and no later than the last moment the whole
// preview still fits. An unknown duration (0 or less) only clamps at 0.
func ClampStart(start, duration float64) float64 {
	start = max(start, 0)
	if duration <= 0 {
		return start
	}
	return min(start, max(duration-LengthSeconds, 0))
}

// bestWindowStart finds where the window of LengthSeconds with the highest mean
// intensity begins, trying every slice boundary. found is false without usable
// markers.
func bestWindowStart(markers []music.HeatMarker, duration float64) (start float64, found bool) {
	if len(markers) == 0 {
		return 0, false
	}
	bestIntensity := -1.0
	for _, marker := range markers {
		candidate := float64(marker.StartMillis) / 1000
		if candidate < minimumHeatMapSeconds || (duration > 0 && candidate+LengthSeconds > duration) {
			continue
		}
		intensity := meanIntensity(markers, candidate, candidate+LengthSeconds)
		if intensity > bestIntensity {
			bestIntensity = intensity
			start = candidate
			found = true
		}
	}
	return start, found
}

// meanIntensity averages the curve over [from, to) in seconds, each slice
// weighted by how much of it falls inside.
func meanIntensity(markers []music.HeatMarker, from, to float64) float64 {
	weighted, covered := 0.0, 0.0
	for _, marker := range markers {
		sliceStart := float64(marker.StartMillis) / 1000
		sliceEnd := sliceStart + float64(marker.DurationMillis)/1000
		overlap := min(sliceEnd, to) - max(sliceStart, from)
		if overlap <= 0 {
			continue
		}
		weighted += marker.Intensity * overlap
		covered += overlap
	}
	if covered == 0 {
		return 0
	}
	return weighted / covered
}
