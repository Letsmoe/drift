package mobile

import (
	"context"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
)

// maxArtistSongs caps how many songs ArtistSongs collects: a few hundred is
// every song of any artist worth playing in one go, and each further page of
// 100 is another request the user waits for.
const maxArtistSongs = 500

// artistSongsCatalog is the part of the catalog ArtistSongs reads.
type artistSongsCatalog interface {
	Artist(ctx context.Context, browseID string) (music.ArtistPage, error)
	Playlist(ctx context.Context, browseID string) (music.PlaylistPage, error)
	PlaylistContinuation(ctx context.Context, token string) (music.PlaylistTracks, error)
}

// ArtistSongs returns every song of an artist (browse ID) as a music.Track JSON
// array, without disliked and hidden songs. The songs are those of the playlist
// behind the artist page's "Top songs" shelf; a page without one gives the top
// songs it shows.
func (core *Core) ArtistSongs(browseID string) (string, error) {
	page, err := core.artistCatalog.Artist(core.ctx, browseID)
	if err != nil {
		return "", err
	}
	tracks := page.TopSongs
	if page.SongsPlaylistID != "" {
		tracks, err = core.collectArtistSongs(page)
		if err != nil {
			return "", err
		}
	}
	tracks, err = core.withoutDislikedAndHidden(tracks)
	return encodeResult(tracks, err)
}

// collectArtistSongs reads the songs playlist page by page. A failure after the
// first page keeps what was read, so a flaky connection still plays something.
func (core *Core) collectArtistSongs(page music.ArtistPage) ([]music.Track, error) {
	first, err := core.artistCatalog.Playlist(core.ctx, page.SongsPlaylistID)
	if err != nil {
		return nil, err
	}
	collected := newTrackCollector(maxArtistSongs)
	collected.add(first.Tracks)

	token := first.Continuation
	for token != "" && !collected.full() {
		more, err := core.artistCatalog.PlaylistContinuation(core.ctx, token)
		if err != nil {
			core.logger.Warn("artist songs: continuation", "artist", page.ID, "error", err)
			break
		}
		collected.add(more.Tracks)
		token = more.Continuation
	}
	if len(collected.tracks) == 0 {
		return page.TopSongs, nil
	}
	return collected.tracks, nil
}

// trackCollector gathers tracks up to a limit, skipping repeated video IDs.
type trackCollector struct {
	limit  int
	seen   map[string]bool
	tracks []music.Track
}

func newTrackCollector(limit int) *trackCollector {
	return &trackCollector{limit: limit, seen: map[string]bool{}, tracks: []music.Track{}}
}

func (collector *trackCollector) full() bool {
	return len(collector.tracks) >= collector.limit
}

func (collector *trackCollector) add(tracks []music.Track) {
	for _, track := range tracks {
		if collector.full() {
			return
		}
		if collector.seen[track.VideoID] {
			continue
		}
		collector.seen[track.VideoID] = true
		collector.tracks = append(collector.tracks, track)
	}
}

// withoutDislikedAndHidden drops what the user never wants played in a bulk queue.
func (core *Core) withoutDislikedAndHidden(tracks []music.Track) ([]music.Track, error) {
	if core.library == nil {
		return tracks, nil
	}
	videoIDs := make([]string, 0, len(tracks))
	for _, track := range tracks {
		videoIDs = append(videoIDs, track.VideoID)
	}
	ratings, err := core.library.Ratings(core.ctx, videoIDs)
	if err != nil {
		return nil, err
	}
	kept := make([]music.Track, 0, len(tracks))
	for _, track := range core.withoutHidden(tracks, "") {
		if ratings[track.VideoID] == library.RatingDislike {
			continue
		}
		kept = append(kept, track)
	}
	return kept, nil
}
