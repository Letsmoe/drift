package music

// HeatMarker is one slice of YouTube's "most replayed" curve: how often viewers
// replay this part of a track, relative to the most replayed slice.
type HeatMarker struct {
	StartMillis    int64 `json:"startMillis"`
	DurationMillis int64 `json:"durationMillis"`
	// Intensity is in [0, 1]; 1 is the most replayed slice of the track.
	Intensity float64 `json:"intensity"`
}
