package recommend

import (
	"context"
	"database/sql"
	"fmt"
	"slices"
	"time"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
)

// Impression surfaces of Discover. A track shown on either is out of Discover
// for discoverSeenWindow.
const (
	// SurfaceDiscover marks previews whose view counts for taste: an ignored
	// impression for a quick swipe, a clicked one for a long listen.
	SurfaceDiscover = "discover"
	// surfaceDiscoverSeen marks previews heard too briefly to say anything
	// about taste in a long listen's sense, but too long to be a quick swipe.
	surfaceDiscoverSeen = "discover:seen"
)

// discoverQueue is the memoized order Discover pages through.
type discoverQueue struct {
	builtAt time.Time
	ranked  []Item
}

// discoverExclusionsQuery reads every track Discover must not offer: played
// ever, liked, or shown in Discover since ?.
const discoverExclusionsQuery = `SELECT video_id FROM play
	UNION SELECT video_id FROM track_rating WHERE rating = 1
	UNION SELECT video_id FROM impression WHERE surface IN ('` + SurfaceDiscover + `', '` + surfaceDiscoverSeen + `') AND shown_at >= ?`

// Discover returns one page of songs to preview: the ranked feed with the
// current steering, minus everything the user already played, liked or was
// shown in Discover lately, re-ranked for variety. Disliked, hidden and blocked
// tracks are already out of the ranking.
//
// Offset 0 builds the queue afresh, so a new session never repeats what the
// last one showed; later pages read that queue, so they neither overlap nor
// skip. refresh also re-ranks the underlying feed.
func (e *Engine) Discover(ctx context.Context, limit, offset int, refresh bool) ([]Item, error) {
	e.mutex.Lock()
	defer e.mutex.Unlock()
	if offset == 0 || refresh || !e.discover.freshFor(e.now()) {
		queue, err := e.buildDiscoverQueue(ctx, refresh)
		if err != nil {
			return nil, err
		}
		e.discover = queue
	}
	return page(e.discover.ranked, limit, offset), nil
}

// freshFor reports whether the queue can still serve later pages.
func (queue *discoverQueue) freshFor(now time.Time) bool {
	return queue != nil && now.Sub(queue.builtAt) < discoverCacheTTL
}

// buildDiscoverQueue filters the scored feed down to songs the user has not met.
func (e *Engine) buildDiscoverQueue(ctx context.Context, refresh bool) (*discoverQueue, error) {
	maxAge := feedCacheTTL
	if refresh {
		maxAge = 0
	}
	feed, err := e.rankedFeedLocked(ctx, maxAge)
	if err != nil {
		return nil, err
	}
	now := e.now()
	known, err := e.discoverExclusions(ctx, now)
	if err != nil {
		return nil, err
	}
	steering, err := e.Steering(ctx)
	if err != nil {
		return nil, err
	}
	fresh := filterItems(feed.scored, func(item Item) bool { return !known[item.Track.VideoID] })
	return &discoverQueue{builtAt: now, ranked: rerank(slices.Clone(fresh), steering)}, nil
}

// discoverExclusions reads the tracks Discover leaves out.
func (e *Engine) discoverExclusions(ctx context.Context, now time.Time) (map[string]bool, error) {
	known := map[string]bool{}
	since := library.FormatTime(now.Add(-discoverSeenWindow))
	err := e.queryRows(ctx, discoverExclusionsQuery, []any{since}, func(rows *sql.Rows) error {
		var videoID string
		err := rows.Scan(&videoID)
		known[videoID] = true
		return wrapScan(err)
	})
	return known, err
}

// DiscoverOutcome is what a preview's watch time says about the track.
type DiscoverOutcome int

const (
	// DiscoverSeen is a preview heard for a while, with no verdict.
	DiscoverSeen DiscoverOutcome = iota
	// DiscoverSkipped is a preview swiped away at once.
	DiscoverSkipped
	// DiscoverListened is a preview heard long enough to count as interest.
	DiscoverListened
)

// DiscoverOutcomeOf classifies a preview by how long it was heard.
func DiscoverOutcomeOf(watchedSeconds float64) DiscoverOutcome {
	if watchedSeconds < discoverSkipSeconds {
		return DiscoverSkipped
	}
	if watchedSeconds >= discoverListenSeconds {
		return DiscoverListened
	}
	return DiscoverSeen
}

// impressionOf is the impression a preview view is recorded as. A skip is an
// unclicked impression that the profile reads as ignored, a long listen a
// clicked one; both carry the candidate source so the signals keep their origin.
func impressionOf(videoID, source string, outcome DiscoverOutcome) library.Impression {
	impression := library.Impression{VideoID: videoID, Source: source, Surface: SurfaceDiscover}
	switch outcome {
	case DiscoverListened:
		impression.Clicked = true
	case DiscoverSeen:
		impression.Surface = surfaceDiscoverSeen
	case DiscoverSkipped:
	}
	return impression
}

// RecordDiscoverView stores what a preview taught: through the library's
// impressions only, with no play row, so Discover never lands in the history.
// source is the Item.Source the track was served from. The track is kept in
// the library so the signal reaches its artist and album. It returns what the
// view counted as.
func (e *Engine) RecordDiscoverView(ctx context.Context, track music.Track, source string, watchedSeconds float64) (DiscoverOutcome, error) {
	outcome := DiscoverOutcomeOf(watchedSeconds)
	err := e.library.SaveTracks(ctx, []music.Track{track}, music.ItemKindSong)
	if err != nil {
		return outcome, fmt.Errorf("recommend: keep previewed track: %w", err)
	}
	err = e.library.RecordImpressions(ctx, []library.Impression{impressionOf(track.VideoID, source, outcome)})
	return outcome, err
}
