// Package recommend is the recommendation engine: candidate generation from
// YouTube Music's radio, artist pages, searches and home feed plus the local
// library, a transparent weighted ranking against a time-decayed taste
// profile, and diversity-aware re-ranking.
//
// The taste profile is computed on demand rather than stored: the signal
// tables hold one row per user action inside a bounded window, so the
// aggregation stays small and there is no cache to invalidate on every like
// or play. The ranked feed itself is memoized for pagination (see
// feedCacheTTL). Catalog responses are cached in the library.
package recommend

import (
	"context"
	"log/slog"
	"slices"
	"sync"
	"sync/atomic"
	"time"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/queue"
)

// The engine plugs into the queue's autoplay.
var _ queue.Extender = (*Engine)(nil)

// Engine ranks recommendations. Safe for concurrent use.
type Engine struct {
	library *library.Library
	catalog *cachedCatalog
	logger  *slog.Logger
	// now is the clock, swappable in tests.
	now func() time.Time
	// zone is the user's time zone, which decides the hour of day taste is
	// weighed at; unset means the machine's local zone.
	zone atomic.Pointer[time.Location]

	mutex sync.Mutex
	cache *rankedFeed
	// discover is the memoized discovery queue, see Discover.
	discover *discoverQueue
}

// Option configures New.
type Option func(*Engine)

// WithLogger sets the logger failing sources are reported to.
func WithLogger(logger *slog.Logger) Option {
	return func(engine *Engine) {
		engine.logger = logger
	}
}

// WithClock replaces the wall clock, for tests.
func WithClock(now func() time.Time) Option {
	return func(engine *Engine) {
		engine.now = now
	}
}

// WithLocation sets the user's time zone, see SetLocation.
func WithLocation(location *time.Location) Option {
	return func(engine *Engine) {
		engine.zone.Store(location)
	}
}

// SetLocation sets the user's time zone, which decides the hour of day the
// taste leans towards and the daypart of the "Your evening mix" row. Apps set
// it from the system zone, as the machine's own zone is not always known to
// the process. A zone that puts the user in another daypart makes the
// memoized feed stale at once.
func (e *Engine) SetLocation(location *time.Location) {
	e.zone.Store(location)
}

// location returns the user's time zone.
func (e *Engine) location() *time.Location {
	location := e.zone.Load()
	if location == nil {
		return time.Local
	}
	return location
}

// daypartAt returns the daypart of moment in the user's time zone.
func (e *Engine) daypartAt(moment time.Time) Daypart {
	return DaypartAt(moment.In(e.location()))
}

// rankedFeed is one full ranking pass.
type rankedFeed struct {
	builtAt time.Time
	// daypart is the daypart the ranking was built in; a ranking is only
	// served while the user is still in it.
	daypart Daypart
	// scored holds every eligible candidate, best score first.
	scored []Item
	// ranked is the re-ranked feed order.
	ranked []Item
}

// New returns an engine reading the user's signals from lib and the catalog
// from catalog.
func New(lib *library.Library, catalog Catalog, options ...Option) *Engine {
	engine := &Engine{library: lib, logger: slog.New(slog.DiscardHandler), now: time.Now}
	for _, option := range options {
		option(engine)
	}
	engine.catalog = &cachedCatalog{library: lib, source: catalog, logger: engine.logger}
	return engine
}

// Feed returns one page of the ranked feed. Offset 0 re-ranks once the
// ranking is older than feedFirstPageTTL (a reload shows the same feed), or
// always when refresh is set; later pages read the same ranking while it is
// fresh, so pages neither overlap nor skip as impressions shift the scores.
func (e *Engine) Feed(ctx context.Context, limit, offset int, refresh bool) ([]Item, error) {
	maxAge := feedCacheTTL
	if offset == 0 {
		maxAge = feedFirstPageTTL
	}
	if refresh {
		maxAge = 0
	}
	feed, err := e.rankedFeed(ctx, maxAge)
	if err != nil {
		return nil, err
	}
	return page(feed.ranked, limit, offset), nil
}

// Rows groups the ranked candidates by reason into titled rows ("Because you
// listened to X", "More from <artist>", ...), strongest row first.
func (e *Engine) Rows(ctx context.Context, rowLimit, perRow int) ([]Row, error) {
	feed, err := e.rankedFeed(ctx, feedCacheTTL)
	if err != nil {
		return nil, err
	}
	return groupRows(feed.scored, madeForYouTracks(feed.ranked), rowLimit, perRow), nil
}

// madeForYouTracks returns the video IDs of the feed's first page.
func madeForYouTracks(ranked []Item) map[string]bool {
	videoIDs := map[string]bool{}
	for _, item := range ranked[:min(madeForYouSize, len(ranked))] {
		videoIDs[item.Track.VideoID] = true
	}
	return videoIDs
}

// Profile returns the current taste profile.
func (e *Engine) Profile(ctx context.Context) (*Profile, error) {
	profile, _, err := e.profileAt(ctx, e.now())
	return profile, err
}

// Block stores a "Don't recommend" choice for a track (video ID) or an artist
// (browse ID) and drops it from the memoized feed.
func (e *Engine) Block(ctx context.Context, kind library.BlockKind, id, name string) error {
	if err := e.library.BlockRecommendation(ctx, kind, id, name); err != nil {
		return err
	}
	return e.ApplyExclusions(ctx)
}

// Unblock lifts a block; the item can come back at the next re-rank.
func (e *Engine) Unblock(ctx context.Context, kind library.BlockKind, id string) error {
	return e.library.UnblockRecommendation(ctx, kind, id)
}

// ApplyExclusions drops newly disliked or blocked tracks from the memoized
// ranking. Call it after a dislike or block: the feed loses those tracks
// without re-ranking, so nothing else on screen moves.
func (e *Engine) ApplyExclusions(ctx context.Context) error {
	profile, _, err := e.profileAt(ctx, e.now())
	if err != nil {
		return err
	}
	e.mutex.Lock()
	defer e.mutex.Unlock()
	kept := func(item Item) bool { return !profile.excludes(item.Track) }
	if e.discover != nil {
		e.discover = &discoverQueue{builtAt: e.discover.builtAt, ranked: filterItems(e.discover.ranked, kept)}
	}
	if e.cache == nil {
		return nil
	}
	e.cache = &rankedFeed{
		builtAt: e.cache.builtAt,
		daypart: e.cache.daypart,
		scored:  filterItems(e.cache.scored, kept),
		ranked:  filterItems(e.cache.ranked, kept),
	}
	return nil
}

func filterItems(items []Item, keep func(Item) bool) []Item {
	kept := make([]Item, 0, len(items))
	for _, item := range items {
		if keep(item) {
			kept = append(kept, item)
		}
	}
	return kept
}

// rankedFeed returns the memoized ranking, rebuilding it when it is older than
// maxAge.
func (e *Engine) rankedFeed(ctx context.Context, maxAge time.Duration) (*rankedFeed, error) {
	e.mutex.Lock()
	defer e.mutex.Unlock()
	return e.rankedFeedLocked(ctx, maxAge)
}

// rankedFeedLocked is rankedFeed for callers that hold the mutex.
func (e *Engine) rankedFeedLocked(ctx context.Context, maxAge time.Duration) (*rankedFeed, error) {
	if e.cache.freshFor(e.now(), maxAge, e.daypartAt(e.now())) {
		return e.cache, nil
	}
	feed, err := e.buildFeed(ctx)
	if err != nil {
		return nil, err
	}
	e.cache = feed
	return feed, nil
}

// freshFor reports whether the cached ranking can serve a request that
// accepts rankings up to maxAge old and was built in the same daypart.
func (feed *rankedFeed) freshFor(now time.Time, maxAge time.Duration, daypart Daypart) bool {
	return feed != nil && feed.daypart == daypart && now.Sub(feed.builtAt) < maxAge
}

// buildFeed runs the full pipeline: snapshot, candidates, scoring, re-ranking.
func (e *Engine) buildFeed(ctx context.Context) (*rankedFeed, error) {
	state, err := e.takeSnapshot(ctx)
	if err != nil {
		return nil, err
	}
	pool, err := e.generateCandidates(ctx, state)
	if err != nil {
		return nil, err
	}
	scored := scoreCandidates(pool.list(), state)
	return &rankedFeed{
		builtAt: state.now, daypart: state.daypart, scored: scored, ranked: rerank(slices.Clone(scored), state.steering),
	}, nil
}

// page slices one page out of the feed.
func page(items []Item, limit, offset int) []Item {
	if offset >= len(items) || limit <= 0 || offset < 0 {
		return []Item{}
	}
	end := min(offset+limit, len(items))
	return slices.Clone(items[offset:end])
}
