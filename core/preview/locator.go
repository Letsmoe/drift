package preview

import (
	"context"
	"log/slog"
	"sync/atomic"
	"time"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
)

const (
	// heatMapCacheTTL is how long a heat map is kept; the curve moves slowly.
	heatMapCacheTTL = 14 * 24 * time.Hour
	// heatMapTimeout bounds one request, so a slow YouTube only delays a
	// preview by this much before it falls back to the estimate.
	heatMapTimeout = 6 * time.Second
	cacheKeyPrefix = "preview:heatmap:"
)

// HeatMapSource is where heat maps come from; the innertube client satisfies it.
type HeatMapSource interface {
	HeatMap(ctx context.Context, videoID string) ([]music.HeatMarker, error)
}

// Locator finds the preview segment of tracks, caching heat maps in the
// library. Safe for concurrent use.
type Locator struct {
	library   *library.Library
	source    HeatMapSource
	logger    *slog.Logger
	dataSaver atomic.Bool
}

// NewLocator returns a locator reading heat maps from source and keeping them
// in lib.
func NewLocator(lib *library.Library, source HeatMapSource, logger *slog.Logger) *Locator {
	return &Locator{library: lib, source: source, logger: logger}
}

// SetDataSaver turns data saver on or off. While on, [Locator.Locate] never
// asks YouTube for a heat map (the response is about 400 KB per track) and
// answers like [Locator.Quick]: a cached curve or the estimate.
func (locator *Locator) SetDataSaver(enabled bool) {
	locator.dataSaver.Store(enabled)
}

// Quick returns the segment without any network request: from the cached heat
// map when there is one, else the estimate.
func (locator *Locator) Quick(ctx context.Context, track music.Track) Segment {
	markers, found := locator.cachedHeatMap(ctx, track.VideoID)
	if !found {
		return Estimate(track.VideoID, track.DurationSeconds)
	}
	return FromHeatMap(track.VideoID, track.DurationSeconds, markers)
}

// Locate returns the segment, asking YouTube for the heat map when it is not
// cached. A failing request falls back to the estimate and is not cached, so a
// later call tries again; a track YouTube has no heat map for is cached as such.
func (locator *Locator) Locate(ctx context.Context, track music.Track) Segment {
	if locator.dataSaver.Load() {
		return locator.Quick(ctx, track)
	}
	markers, found := locator.cachedHeatMap(ctx, track.VideoID)
	if !found {
		fetched, ok := locator.fetchHeatMap(ctx, track.VideoID)
		if !ok {
			return Estimate(track.VideoID, track.DurationSeconds)
		}
		markers = fetched
	}
	return FromHeatMap(track.VideoID, track.DurationSeconds, markers)
}

func (locator *Locator) cachedHeatMap(ctx context.Context, videoID string) ([]music.HeatMarker, bool) {
	var markers []music.HeatMarker
	found, err := locator.library.CacheGet(ctx, cacheKeyPrefix+videoID, &markers)
	if err != nil {
		locator.logger.Warn("preview: cache read failed", "videoId", videoID, "error", err)
		return nil, false
	}
	return markers, found
}

func (locator *Locator) fetchHeatMap(ctx context.Context, videoID string) ([]music.HeatMarker, bool) {
	fetchCtx, cancel := context.WithTimeout(ctx, heatMapTimeout)
	defer cancel()
	markers, err := locator.source.HeatMap(fetchCtx, videoID)
	if err != nil {
		locator.logger.Debug("preview: heat map unavailable, estimating", "videoId", videoID, "error", err)
		return nil, false
	}
	err = locator.library.CachePut(ctx, cacheKeyPrefix+videoID, markers, heatMapCacheTTL)
	if err != nil {
		locator.logger.Warn("preview: cache write failed", "videoId", videoID, "error", err)
	}
	return markers, true
}
