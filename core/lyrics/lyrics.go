// Package lyrics finds a track's lyrics: YouTube Music's own (synced when YouTube
// has timestamps) and, when the user allows it, LRCLIB as a fallback for synced lyrics.
package lyrics

import (
	"context"
	"log/slog"
	"sync"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
)

// YouTube is the part of the innertube client the service needs.
type YouTube interface {
	Lyrics(ctx context.Context, videoID string) (music.Lyrics, bool, error)
}

// Finder looks lyrics up by track metadata (LRCLIB).
type Finder interface {
	Find(ctx context.Context, track music.Track) (music.Lyrics, bool, error)
}

// Options are per-request choices made by the app.
type Options struct {
	// AllowLRCLIB sends title, artist, album and duration to lrclib.net when
	// YouTube has no synced lyrics. Off by default: it is a third-party service.
	AllowLRCLIB bool
}

// Store remembers lyrics per video, so a track is looked up once. *library.Library
// implements it; lyrics of downloaded videos stay in it for offline use.
type Store interface {
	// CachedLyrics returns the remembered answer; withLRCLIB says whether it may come
	// from a lookup that asked LRCLIB.
	CachedLyrics(ctx context.Context, videoID string, withLRCLIB bool) (library.LyricsEntry, bool, error)
	// StaleLyrics returns any remembered lyrics, even expired ones, for when the network fails.
	StaleLyrics(ctx context.Context, videoID string, withLRCLIB bool) (library.LyricsEntry, bool, error)
	StoreLyrics(ctx context.Context, videoID string, withLRCLIB bool, entry library.LyricsEntry) error
}

// Service combines the lyrics sources.
type Service struct {
	youtube YouTube
	lrclib  Finder
	logger  *slog.Logger

	mutex sync.RWMutex
	store Store
}

// New creates a Service; lrclib may be nil to disable the fallback entirely.
func New(youtube YouTube, lrclib Finder, logger *slog.Logger) *Service {
	if logger == nil {
		logger = slog.Default()
	}
	return &Service{youtube: youtube, lrclib: lrclib, logger: logger}
}

// UseStore makes the service remember every answer in store and read it before
// asking a source. Apps call it once the library is open.
func (service *Service) UseStore(store Store) {
	service.mutex.Lock()
	defer service.mutex.Unlock()
	service.store = store
}

func (service *Service) currentStore() Store {
	service.mutex.RLock()
	defer service.mutex.RUnlock()
	return service.store
}

// Lyrics returns the best lyrics for track: YouTube's synced lyrics, then LRCLIB's
// synced lyrics, then plain lyrics from either. The bool is false when no source has any.
// With a store, an earlier answer is returned without asking again, and when the sources
// cannot be reached the remembered lyrics are returned even if they are old.
func (service *Service) Lyrics(ctx context.Context, track music.Track, options Options) (music.Lyrics, bool, error) {
	store := service.currentStore()
	if store == nil {
		result := service.lookUp(ctx, track, options)
		return result.lyrics, result.found, result.err
	}
	withLRCLIB := options.AllowLRCLIB && service.lrclib != nil
	remembered, cached, err := store.CachedLyrics(ctx, track.VideoID, withLRCLIB)
	if err != nil {
		service.logger.Warn("lyrics cache read failed", "videoId", track.VideoID, "error", err)
	}
	if cached {
		return remembered.Lyrics, remembered.Found, nil
	}
	result := service.lookUp(ctx, track, options)
	if !result.complete {
		return service.rememberedOrResult(ctx, store, track.VideoID, withLRCLIB, result)
	}
	storeErr := store.StoreLyrics(ctx, track.VideoID, withLRCLIB, library.LyricsEntry{Lyrics: result.lyrics, Found: result.found})
	if storeErr != nil {
		service.logger.Warn("lyrics cache write failed", "videoId", track.VideoID, "error", storeErr)
	}
	return result.lyrics, result.found, nil
}

// rememberedOrResult answers a lookup that did not complete: lyrics found anyway are
// kept as they are, otherwise old remembered lyrics beat an error.
func (service *Service) rememberedOrResult(ctx context.Context, store Store, videoID string, withLRCLIB bool, result lookupResult) (music.Lyrics, bool, error) {
	if result.found {
		return result.lyrics, true, result.err
	}
	stale, found, err := store.StaleLyrics(ctx, videoID, withLRCLIB)
	if err != nil {
		service.logger.Warn("lyrics cache read failed", "videoId", videoID, "error", err)
	}
	if found {
		return stale.Lyrics, true, nil
	}
	return result.lyrics, result.found, result.err
}

// lookupResult is what the sources answered. complete is false when a source that
// was asked failed, so the answer may be missing something and must not be remembered.
type lookupResult struct {
	lyrics   music.Lyrics
	found    bool
	err      error
	complete bool
}

func (service *Service) lookUp(ctx context.Context, track music.Track, options Options) lookupResult {
	youtubeLyrics, youtubeFound, youtubeErr := service.youtube.Lyrics(ctx, track.VideoID)
	if youtubeFound && youtubeLyrics.Synced {
		return lookupResult{lyrics: youtubeLyrics, found: true, complete: true}
	}
	if !options.AllowLRCLIB || service.lrclib == nil {
		return lookupResult{lyrics: youtubeLyrics, found: youtubeFound, err: youtubeErr, complete: youtubeErr == nil}
	}

	lrclibLyrics, lrclibFound, lrclibErr := service.lrclib.Find(ctx, track)
	if lrclibErr != nil {
		service.logger.Debug("lrclib lookup failed", "videoId", track.VideoID, "error", lrclibErr)
	}
	complete := youtubeErr == nil && lrclibErr == nil
	if lrclibFound && lrclibLyrics.Synced {
		return lookupResult{lyrics: lrclibLyrics, found: true, complete: complete}
	}
	if youtubeFound {
		return lookupResult{lyrics: youtubeLyrics, found: true, complete: complete}
	}
	if lrclibFound {
		return lookupResult{lyrics: lrclibLyrics, found: true, complete: complete}
	}
	return lookupResult{err: firstError(youtubeErr, lrclibErr), complete: complete}
}

func firstError(errs ...error) error {
	for _, err := range errs {
		if err != nil {
			return err
		}
	}
	return nil
}
