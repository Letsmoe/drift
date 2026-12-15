// Package releases is the new releases feed: albums and singles of followed
// and strongly liked artists. It reads the artists' pages, remembers when
// Drift first saw each release in the library and calls a release new for
// releaseWindow after that. Artist pages carry a year but no exact date, so
// "new" is new to Drift, not the release day.
package releases

import (
	"context"
	"errors"
	"fmt"
	"log/slog"
	"sync"
	"time"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
	"github.com/letsmoe/drift/core/recommend"
)

const (
	// releaseWindow is how long a release counts as new after Drift first saw it.
	releaseWindow = 60 * 24 * time.Hour
	// refreshInterval is how often Run reads the artist pages again.
	refreshInterval = 12 * time.Hour
	// pageCacheTTL is how long an artist's parsed releases are reused; a little
	// shorter than refreshInterval so a scheduled refresh always reads afresh.
	pageCacheTTL = 11 * time.Hour
	// minimumAffinity and maximumLovedArtists pick the artists beyond the
	// followed ones: the taste profile's strongest, affinity in [-1, 1].
	minimumAffinity     = 0.35
	maximumLovedArtists = 30
	// fetchConcurrency is how many artist pages are read at once.
	fetchConcurrency = 4
	fetchTimeout     = 15 * time.Second
	// startDelay lets the app settle before the first refresh.
	startDelay = 20 * time.Second
)

// ErrNoArtistReachable is returned by Refresh when every artist page failed,
// which usually means being offline.
var ErrNoArtistReachable = errors.New("releases: no artist page could be read")

// Catalog is the part of YouTube Music the feed reads; the innertube client
// satisfies it.
type Catalog interface {
	Artist(ctx context.Context, browseID string) (music.ArtistPage, error)
}

// Taste tells which artists the user loves; the recommendation engine
// satisfies it.
type Taste interface {
	Profile(ctx context.Context) (*recommend.Profile, error)
}

// Service reads and stores the releases. Safe for concurrent use.
type Service struct {
	library *library.Library
	catalog Catalog
	taste   Taste
	logger  *slog.Logger
	now     func() time.Time

	refreshMutex sync.Mutex
}

// Option configures New.
type Option func(*Service)

// WithLogger sets the logger skipped artists are reported to.
func WithLogger(logger *slog.Logger) Option {
	return func(service *Service) {
		service.logger = logger
	}
}

// WithClock replaces the wall clock, for tests.
func WithClock(now func() time.Time) Option {
	return func(service *Service) {
		service.now = now
	}
}

// New returns a service storing releases in lib.
func New(lib *library.Library, catalog Catalog, taste Taste, options ...Option) *Service {
	service := &Service{library: lib, catalog: catalog, taste: taste, logger: slog.New(slog.DiscardHandler), now: time.Now}
	for _, option := range options {
		option(service)
	}
	return service
}

// filter is what counts as new right now.
func (service *Service) filter() library.ReleaseFilter {
	since := service.now().Add(-releaseWindow)
	return library.ReleaseFilter{Since: since, MinYear: since.Year()}
}

// List returns the new releases, newest first.
func (service *Service) List(ctx context.Context) ([]library.Release, error) {
	return service.library.Releases(ctx, service.filter())
}

// UnseenCount counts the new releases the user has not looked at.
func (service *Service) UnseenCount(ctx context.Context) (int, error) {
	return service.library.UnseenReleaseCount(ctx, service.filter())
}

// MarkSeen marks releases as looked at.
func (service *Service) MarkSeen(ctx context.Context, ids []string) error {
	return service.library.MarkReleasesSeen(ctx, ids)
}

// MarkAllSeen marks every release as looked at.
func (service *Service) MarkAllSeen(ctx context.Context) error {
	return service.library.MarkAllReleasesSeen(ctx)
}

// TakeAnnouncements returns the unseen new releases no notification announced
// yet and marks them announced.
func (service *Service) TakeAnnouncements(ctx context.Context) ([]library.Release, error) {
	return service.library.TakeReleaseAnnouncements(ctx, service.filter())
}

// Refresh reads the pages of the followed and loved artists, 4 at a time, and
// returns the releases that are new to the library. An artist that fails is
// skipped; when all of them fail the error is ErrNoArtistReachable.
func (service *Service) Refresh(ctx context.Context) ([]library.Release, error) {
	service.refreshMutex.Lock()
	defer service.refreshMutex.Unlock()
	artists, err := service.watchedArtists(ctx)
	if err != nil {
		return nil, err
	}
	found, failures := service.readArtists(ctx, artists)
	if len(artists) > 0 && failures == len(artists) {
		return nil, ErrNoArtistReachable
	}
	added, err := service.library.SaveReleases(ctx, found)
	if err != nil {
		return nil, fmt.Errorf("releases: %w", err)
	}
	return added, nil
}

// readArtists returns every release the artists' pages list and how many
// artists could not be read.
func (service *Service) readArtists(ctx context.Context, artists []watchedArtist) ([]library.Release, int) {
	var mutex sync.Mutex
	var group sync.WaitGroup
	slots := make(chan struct{}, fetchConcurrency)
	found := []library.Release{}
	failures := 0
	for _, artist := range artists {
		group.Add(1)
		go func() {
			defer group.Done()
			slots <- struct{}{}
			defer func() { <-slots }()
			releases, err := service.artistReleases(ctx, artist)
			mutex.Lock()
			defer mutex.Unlock()
			if err != nil {
				failures++
				service.logger.Debug("releases: artist skipped", "artist", artist.id, "error", err)
				return
			}
			found = append(found, releases...)
		}()
	}
	group.Wait()
	return found, failures
}

// artistReleases returns an artist's releases through the response cache.
func (service *Service) artistReleases(ctx context.Context, artist watchedArtist) ([]library.Release, error) {
	key := "releases:artist:" + artist.id
	var cached []library.Release
	found, err := service.library.CacheGet(ctx, key, &cached)
	if err != nil {
		service.logger.Warn("releases: cache read failed", "key", key, "error", err)
	}
	if found {
		return cached, nil
	}
	fetchCtx, cancel := context.WithTimeout(ctx, fetchTimeout)
	defer cancel()
	page, err := service.catalog.Artist(fetchCtx, artist.id)
	if err != nil {
		return nil, fmt.Errorf("read artist %s: %w", artist.id, err)
	}
	releases := releasesOf(page, artist.id, artist.name)
	err = service.library.CachePut(ctx, key, releases, pageCacheTTL)
	if err != nil {
		service.logger.Warn("releases: cache write failed", "key", key, "error", err)
	}
	return releases, nil
}

// Run refreshes after a short delay and then every twelve hours until ctx
// ends; onNew receives the releases each refresh found, when there are any.
func (service *Service) Run(ctx context.Context, onNew func([]library.Release)) {
	wait := startDelay
	for {
		select {
		case <-ctx.Done():
			return
		case <-time.After(wait):
		}
		service.refreshAndReport(ctx, onNew)
		wait = refreshInterval
	}
}

func (service *Service) refreshAndReport(ctx context.Context, onNew func([]library.Release)) {
	added, err := service.Refresh(ctx)
	if err != nil {
		service.logger.Debug("releases: refresh failed", "error", err)
		return
	}
	if len(added) > 0 && onNew != nil {
		onNew(added)
	}
}
