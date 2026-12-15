package lyrics

import (
	"context"
	"fmt"
	"log/slog"
	"sort"
	"strings"
	"sync"
	"time"

	"github.com/letsmoe/drift/core/music"
)

const (
	// searchCandidates is how many songs of YouTube Music's answer are returned.
	searchCandidates = 12
	// verifiedCandidates is how many of them have their lyrics read, which costs
	// about two requests each.
	verifiedCandidates = 8
	// verificationWorkers is how many lyrics are read at the same time.
	verificationWorkers = 4
	// lyricsReadTimeout is how long one song's lyrics may take before it counts as unreadable.
	lyricsReadTimeout = 8 * time.Second
)

// SongSearcher is the part of the innertube client a lyrics search needs.
type SongSearcher interface {
	SearchSongs(ctx context.Context, query string) ([]music.Track, error)
}

// Reader reads one track's lyrics; Service is the implementation.
type Reader interface {
	Lyrics(ctx context.Context, track music.Track, options Options) (music.Lyrics, bool, error)
}

// Match is a song found by a remembered line of its lyrics.
type Match struct {
	Track music.Track `json:"track"`
	// Snippet is the lyric line (or two) that holds the query; empty when the song's
	// lyrics could not be read or do not hold it, so the song is only YouTube's guess.
	Snippet string `json:"snippet"`
	// LineIndex is the index of the snippet's first line in the song's lyrics.
	LineIndex int `json:"lineIndex"`
	// StartMs is the snippet's timestamp for synced lyrics, 0 otherwise.
	StartMs int64 `json:"startMs"`
	// Score is the share of the query's words found in order, 0 without a snippet.
	Score float64 `json:"score"`
}

// Searcher finds songs by a line of their lyrics. YouTube Music's own song search
// already matches lyrics text, so it supplies the candidates; the songs' lyrics are
// then read to show the matching line and to put the real hits first.
//
// LRCLIB cannot supply candidates: its search only looks at titles, artists and
// albums. It only helps as a lyrics source for songs YouTube has no lyrics for.
type Searcher struct {
	songs  SongSearcher
	lyrics Reader
	logger *slog.Logger
}

// NewSearcher creates a Searcher over a song search and a lyrics source.
func NewSearcher(songs SongSearcher, lyrics Reader, logger *slog.Logger) *Searcher {
	if logger == nil {
		logger = slog.Default()
	}
	return &Searcher{songs: songs, lyrics: lyrics, logger: logger}
}

// Search returns the songs for query: those whose lyrics hold it first, best match
// first, then YouTube's other guesses in its order. options.AllowLRCLIB lets
// lrclib.net supply lyrics for songs YouTube has none for.
func (searcher *Searcher) Search(ctx context.Context, query string, options Options) ([]Match, error) {
	query = strings.TrimSpace(query)
	if query == "" {
		return nil, nil
	}
	tracks, err := searcher.songs.SearchSongs(ctx, query)
	if err != nil {
		return nil, err
	}
	if len(tracks) > searchCandidates {
		tracks = tracks[:searchCandidates]
	}

	matches := searcher.verify(ctx, query, tracks, options)
	if err := ctx.Err(); err != nil {
		return nil, fmt.Errorf("lyrics search: %w", err)
	}
	sort.SliceStable(matches, func(first, second int) bool {
		return matches[first].Score > matches[second].Score
	})
	return matches, nil
}

// verify reads the lyrics of the first verifiedCandidates tracks, keeping the order of tracks.
func (searcher *Searcher) verify(ctx context.Context, query string, tracks []music.Track, options Options) []Match {
	matches := make([]Match, len(tracks))
	var group sync.WaitGroup
	slots := make(chan struct{}, verificationWorkers)
	for index, track := range tracks {
		matches[index] = Match{Track: track}
		if index >= verifiedCandidates {
			continue
		}
		group.Go(func() {
			slots <- struct{}{}
			defer func() { <-slots }()
			matches[index] = searcher.matchTrack(ctx, query, track, options)
		})
	}
	group.Wait()
	return matches
}

func (searcher *Searcher) matchTrack(ctx context.Context, query string, track music.Track, options Options) Match {
	match := Match{Track: track}
	// One slow or throttled song must not hold the whole search back.
	ctx, cancel := context.WithTimeout(ctx, lyricsReadTimeout)
	defer cancel()
	found, ok := searcher.readLyrics(ctx, track, options)
	if !ok {
		return match
	}
	line, matched := matchLines(query, found.Lines)
	if !matched {
		return match
	}
	match.Snippet = line.snippet
	match.LineIndex = line.lineIndex
	match.StartMs = line.startMs
	match.Score = line.score
	return match
}

// readLyrics asks YouTube alone first, so plain YouTube lyrics never send a search
// result to LRCLIB; only a song YouTube has nothing for is looked up there.
func (searcher *Searcher) readLyrics(ctx context.Context, track music.Track, options Options) (music.Lyrics, bool) {
	found, ok, err := searcher.lyrics.Lyrics(ctx, track, Options{})
	if err != nil {
		searcher.logger.Debug("lyrics search: read lyrics", "videoId", track.VideoID, "error", err)
	}
	if ok || !options.AllowLRCLIB {
		return found, ok
	}
	found, ok, err = searcher.lyrics.Lyrics(ctx, track, options)
	if err != nil {
		searcher.logger.Debug("lyrics search: read lyrics from LRCLIB", "videoId", track.VideoID, "error", err)
	}
	return found, ok
}
