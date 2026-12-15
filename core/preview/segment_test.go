package preview

import (
	"math"
	"testing"

	"github.com/letsmoe/drift/core/music"
)

// curve builds one slice per second whose intensity is intensityAt(second).
func curve(seconds int, intensityAt func(second int) float64) []music.HeatMarker {
	markers := make([]music.HeatMarker, 0, seconds)
	for second := range seconds {
		markers = append(markers, music.HeatMarker{StartMillis: int64(second) * 1000, DurationMillis: 1000, Intensity: intensityAt(second)})
	}
	return markers
}

func assertSeconds(t *testing.T, label string, got, want float64) {
	t.Helper()
	if math.Abs(got-want) > 1e-9 {
		t.Errorf("%s = %v, want %v", label, got, want)
	}
}

func TestEstimateStartsAtThirtyPercent(t *testing.T) {
	segment := Estimate("a", 200)
	assertSeconds(t, "start", segment.StartSeconds, 60)
	assertSeconds(t, "length", segment.LengthSeconds, 30)
	if segment.Source != SourceEstimate {
		t.Errorf("source = %q", segment.Source)
	}
}

func TestEstimateIsCappedForLongTracks(t *testing.T) {
	assertSeconds(t, "start", Estimate("a", 600).StartSeconds, 60)
}

func TestEstimateFitsShortTracks(t *testing.T) {
	short := Estimate("a", 40)
	assertSeconds(t, "start", short.StartSeconds, 10)
	assertSeconds(t, "length", short.LengthSeconds, 30)

	tiny := Estimate("a", 12)
	assertSeconds(t, "tiny start", tiny.StartSeconds, 0)
	assertSeconds(t, "tiny length", tiny.LengthSeconds, 12)
}

func TestEstimateWithUnknownDuration(t *testing.T) {
	segment := Estimate("a", 0)
	assertSeconds(t, "start", segment.StartSeconds, 0)
	assertSeconds(t, "length", segment.LengthSeconds, LengthSeconds)
}

func TestClampStart(t *testing.T) {
	cases := []struct {
		name            string
		start, duration float64
		want            float64
	}{
		{"negative", -5, 200, 0},
		{"inside", 50, 200, 50},
		{"too late for a whole preview", 190, 200, 170},
		{"track shorter than a preview", 10, 20, 0},
		{"unknown duration keeps the start", 90, 0, 90},
		{"unknown duration still clamps at zero", -3, 0, 0},
	}
	for _, testCase := range cases {
		t.Run(testCase.name, func(t *testing.T) {
			assertSeconds(t, "start", ClampStart(testCase.start, testCase.duration), testCase.want)
		})
	}
}

func TestFromHeatMapPicksTheMostReplayedWindow(t *testing.T) {
	markers := curve(200, func(second int) float64 {
		if second >= 100 && second < 130 {
			return 1
		}
		return 0.2
	})

	segment := FromHeatMap("a", 200, markers)

	// The window starts at 100 s; the preview begins four seconds earlier.
	assertSeconds(t, "start", segment.StartSeconds, 96)
	assertSeconds(t, "length", segment.LengthSeconds, 30)
	if segment.Source != SourceHeatMap {
		t.Errorf("source = %q", segment.Source)
	}
}

func TestFromHeatMapIgnoresTheIntroSpike(t *testing.T) {
	markers := curve(200, func(second int) float64 {
		if second < 8 {
			return 1
		}
		return 0.4
	})

	segment := FromHeatMap("a", 200, markers)

	if segment.StartSeconds < minimumHeatMapSeconds-leadInSeconds {
		t.Errorf("start = %v, want past the intro", segment.StartSeconds)
	}
}

func TestFromHeatMapNeverRunsPastTheEnd(t *testing.T) {
	markers := curve(100, func(second int) float64 { return float64(second) / 100 })

	segment := FromHeatMap("a", 100, markers)

	if segment.StartSeconds+segment.LengthSeconds > 100 {
		t.Errorf("segment %+v runs past the 100 s track", segment)
	}
}

func TestFromHeatMapFallsBackToTheEstimate(t *testing.T) {
	empty := FromHeatMap("a", 200, nil)
	if empty.Source != SourceEstimate {
		t.Errorf("empty curve: source = %q, want estimate", empty.Source)
	}

	tooShort := FromHeatMap("a", 30, curve(30, func(int) float64 { return 1 }))
	if tooShort.Source != SourceEstimate {
		t.Errorf("30 s track: source = %q, want estimate", tooShort.Source)
	}
}
