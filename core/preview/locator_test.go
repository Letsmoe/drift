package preview

import (
	"context"
	"errors"
	"log/slog"
	"path/filepath"
	"testing"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
)

// fakeSource serves a fixed curve, counts requests and can fail.
type fakeSource struct {
	markers []music.HeatMarker
	failing bool
	calls   int
}

func (source *fakeSource) HeatMap(context.Context, string) ([]music.HeatMarker, error) {
	source.calls++
	if source.failing {
		return nil, errors.New("offline")
	}
	return source.markers, nil
}

func newTestLocator(t *testing.T, source *fakeSource) *Locator {
	t.Helper()
	lib, err := library.Open(context.Background(), filepath.Join(t.TempDir(), "library.db"))
	if err != nil {
		t.Fatalf("open library: %v", err)
	}
	t.Cleanup(func() { _ = lib.Close() })
	return NewLocator(lib, source, slog.New(slog.DiscardHandler))
}

var testTrack = music.Track{VideoID: "video", DurationSeconds: 200}

func TestLocateUsesAndCachesTheHeatMap(t *testing.T) {
	source := &fakeSource{markers: curve(200, func(second int) float64 {
		if second >= 100 && second < 130 {
			return 1
		}
		return 0.2
	})}
	locator := newTestLocator(t, source)

	if quick := locator.Quick(t.Context(), testTrack); quick.Source != SourceEstimate {
		t.Fatalf("quick before locating = %+v, want the estimate", quick)
	}
	located := locator.Locate(t.Context(), testTrack)
	if located.Source != SourceHeatMap || located.StartSeconds != 96 {
		t.Fatalf("located = %+v, want the heat map window at 96 s", located)
	}
	if quick := locator.Quick(t.Context(), testTrack); quick != located {
		t.Errorf("quick after locating = %+v, want %+v", quick, located)
	}
	locator.Locate(t.Context(), testTrack)
	if source.calls != 1 {
		t.Errorf("source called %d times, want 1", source.calls)
	}
}

func TestLocateRemembersTracksWithoutAHeatMap(t *testing.T) {
	source := &fakeSource{markers: []music.HeatMarker{}}
	locator := newTestLocator(t, source)

	first := locator.Locate(t.Context(), testTrack)
	locator.Locate(t.Context(), testTrack)

	if first.Source != SourceEstimate {
		t.Errorf("segment = %+v, want the estimate", first)
	}
	if source.calls != 1 {
		t.Errorf("source called %d times, want 1", source.calls)
	}
}

func TestLocateFallsBackWithoutCachingAFailure(t *testing.T) {
	source := &fakeSource{failing: true}
	locator := newTestLocator(t, source)

	failed := locator.Locate(t.Context(), testTrack)
	source.failing = false
	source.markers = curve(200, func(int) float64 { return 0.5 })
	retried := locator.Locate(t.Context(), testTrack)

	if failed.Source != SourceEstimate {
		t.Errorf("failed = %+v, want the estimate", failed)
	}
	if retried.Source != SourceHeatMap {
		t.Errorf("retried = %+v, want the heat map after the source recovered", retried)
	}
}

func TestDataSaverNeverFetchesAHeatMapButUsesACachedOne(t *testing.T) {
	source := &fakeSource{markers: curve(200, func(second int) float64 {
		if second >= 100 && second < 130 {
			return 1
		}
		return 0.2
	})}
	locator := newTestLocator(t, source)
	locator.SetDataSaver(true)

	estimated := locator.Locate(t.Context(), testTrack)
	if estimated.Source != SourceEstimate || source.calls != 0 {
		t.Fatalf("with data saver: segment %+v after %d requests, want the estimate and none", estimated, source.calls)
	}

	locator.SetDataSaver(false)
	fetched := locator.Locate(t.Context(), testTrack)
	locator.SetDataSaver(true)
	cached := locator.Locate(t.Context(), testTrack)
	if cached != fetched || cached.Source != SourceHeatMap {
		t.Errorf("cached under data saver = %+v, want the heat map %+v", cached, fetched)
	}
	if source.calls != 1 {
		t.Errorf("source called %d times, want 1", source.calls)
	}
}
