package mobile

import (
	"testing"
	"time"

	"github.com/letsmoe/drift/core/music"
	"github.com/letsmoe/drift/core/preview"
)

const discoverTrackJSON = `{"videoId":"vid1","title":"One","artists":[{"name":"A","id":"a1"}],"durationSeconds":200}`

func TestRecordDiscoverViewNamesTheOutcome(t *testing.T) {
	core, _ := openTestCore(t)
	cases := []struct {
		watched float64
		want    string
	}{
		{1.5, "skipped"},
		{9, "seen"},
		{22, "listened"},
	}
	for _, testCase := range cases {
		outcome, err := core.RecordDiscoverView(discoverTrackJSON, "related:radio", testCase.watched)
		if err != nil {
			t.Fatal(err)
		}
		if outcome != testCase.want {
			t.Errorf("watched %v s: outcome %q, want %q", testCase.watched, outcome, testCase.want)
		}
	}
}

func TestRecordDiscoverViewLeavesNoPlayHistory(t *testing.T) {
	core, _ := openTestCore(t)

	_, err := core.RecordDiscoverView(discoverTrackJSON, "related:radio", 25)
	if err != nil {
		t.Fatal(err)
	}

	recent, err := core.library.RecentTracks(t.Context(), 10)
	if err != nil {
		t.Fatal(err)
	}
	if len(recent) != 0 {
		t.Fatalf("recent tracks = %+v, want none", recent)
	}
}

func TestRecordDiscoverViewRejectsBadTrackJSON(t *testing.T) {
	core, _ := openTestCore(t)

	_, err := core.RecordDiscoverView("{", "related:radio", 3)
	if err == nil {
		t.Fatal("accepted malformed track JSON")
	}
}

func TestDiscoverPreviewReadsTheCachedHeatMap(t *testing.T) {
	core, _ := openTestCore(t)
	markers := make([]music.HeatMarker, 0, 200)
	for second := range 200 {
		intensity := 0.2
		if second >= 120 && second < 150 {
			intensity = 1
		}
		markers = append(markers, music.HeatMarker{StartMillis: int64(second) * 1000, DurationMillis: 1000, Intensity: intensity})
	}
	err := core.library.CachePut(t.Context(), "preview:heatmap:vid1", markers, time.Hour)
	if err != nil {
		t.Fatal(err)
	}

	encoded, err := core.DiscoverPreview(discoverTrackJSON)
	if err != nil {
		t.Fatal(err)
	}

	segment := decodeInto[preview.Segment](t, encoded)
	if segment.Source != preview.SourceHeatMap || segment.StartSeconds != 116 || segment.VideoID != "vid1" {
		t.Fatalf("segment = %+v, want the heat map window starting at 116 s", segment)
	}
}
