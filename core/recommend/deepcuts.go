package recommend

import (
	"context"
	"database/sql"
	"sort"
	"strings"

	"github.com/letsmoe/drift/core/music"
)

// playedTracksQuery lists every track the user ever started.
const playedTracksQuery = `SELECT DISTINCT video_id FROM play`

// playedAlbumsQuery counts, per album, the distinct tracks the user played.
const playedAlbumsQuery = `SELECT t.album_id, COUNT(DISTINCT p.video_id) FROM play p
	JOIN track t ON t.video_id = p.video_id
	WHERE t.album_id IS NOT NULL AND t.album_id != ''
	GROUP BY t.album_id`

// playHistory is what the user has played so far, read to find tracks they
// never played.
type playHistory struct {
	tracks map[string]bool
	// albumTracks maps an album ID to how many of its tracks were played.
	albumTracks map[string]int
}

// readPlayHistory reads the played tracks and the played track count per album.
func (e *Engine) readPlayHistory(ctx context.Context) (playHistory, error) {
	history := playHistory{tracks: map[string]bool{}, albumTracks: map[string]int{}}
	err := e.queryRows(ctx, playedTracksQuery, nil, func(rows *sql.Rows) error {
		var videoID string
		err := rows.Scan(&videoID)
		history.tracks[videoID] = true
		return wrapScan(err)
	})
	if err != nil {
		return history, err
	}
	err = e.queryRows(ctx, playedAlbumsQuery, nil, func(rows *sql.Rows) error {
		var albumIdentifier string
		var playedCount int
		err := rows.Scan(&albumIdentifier, &playedCount)
		history.albumTracks[albumIdentifier] = playedCount
		return wrapScan(err)
	})
	return history, err
}

// deepCutAlbum is one album chosen to be mined, and the index (into the plan's
// artist lists) of the artist it was found on.
type deepCutAlbum struct {
	artistIndex int
	album       music.Item
}

// chooseDeepCutAlbums picks, for the strongest artists, the albums the user
// has played least from, within the budget of album page fetches.
func (plan *sourcePlan) chooseDeepCutAlbums(profile *Profile, history playHistory) {
	plan.history = history
	albumsPerArtist := [][]deepCutAlbum{}
	for index := range plan.artistPages {
		if len(albumsPerArtist) >= deepCutArtistLimit {
			break
		}
		if !plan.isDeepCutArtist(index, profile) {
			continue
		}
		albumsPerArtist = append(albumsPerArtist, leastPlayedAlbums(index, *plan.artistPages[index], history))
	}
	plan.deepCutAlbums = dealAlbums(albumsPerArtist)
	plan.deepCutPages = make([]*music.AlbumPage, len(plan.deepCutAlbums))
}

// isDeepCutArtist reports whether the artist at index was fetched, is loved
// enough and is not blocked.
func (plan *sourcePlan) isDeepCutArtist(index int, profile *Profile) bool {
	if plan.artistPages[index] == nil {
		return false
	}
	artistID := plan.artistIDs[index]
	if profile.BlockedArtists[artistID] {
		return false
	}
	return profile.Artists[artistID] >= deepCutMinimumAffinity
}

// leastPlayedAlbums lists the artist's albums, the ones the user played the
// fewest tracks of first (the page's order breaks ties), at most
// deepCutAlbumsPerArtist.
func leastPlayedAlbums(artistIndex int, page music.ArtistPage, history playHistory) []deepCutAlbum {
	albums := albumsOf(page)
	sort.SliceStable(albums, func(left, right int) bool {
		return history.albumTracks[albums[left].ID] < history.albumTracks[albums[right].ID]
	})
	albums = albums[:min(deepCutAlbumsPerArtist, len(albums))]
	chosen := make([]deepCutAlbum, 0, len(albums))
	for _, album := range albums {
		chosen = append(chosen, deepCutAlbum{artistIndex: artistIndex, album: album})
	}
	return chosen
}

// albumsOf lists the distinct albums of the page's shelves made only of albums
// (albums, singles and EPs).
func albumsOf(page music.ArtistPage) []music.Item {
	albums := []music.Item{}
	seen := map[string]bool{}
	for _, shelf := range page.Shelves {
		if !isAlbumShelf(shelf) {
			continue
		}
		for _, item := range shelf.Items {
			if !seen[item.ID] {
				seen[item.ID] = true
				albums = append(albums, item)
			}
		}
	}
	return albums
}

// isAlbumShelf reports whether every item of a non-empty shelf is an album.
func isAlbumShelf(shelf music.Shelf) bool {
	if len(shelf.Items) == 0 {
		return false
	}
	for _, item := range shelf.Items {
		if item.Kind != music.ItemKindAlbum || item.ID == "" {
			return false
		}
	}
	return true
}

// dealAlbums takes one album from each artist in turn, strongest artist first,
// until deepCutAlbumFetchLimit albums are chosen.
func dealAlbums(albumsPerArtist [][]deepCutAlbum) []deepCutAlbum {
	dealt := []deepCutAlbum{}
	for round := range deepCutAlbumsPerArtist {
		for _, albums := range albumsPerArtist {
			if round < len(albums) && len(dealt) < deepCutAlbumFetchLimit {
				dealt = append(dealt, albums[round])
			}
		}
	}
	return dealt
}

// deepCutTasks fetch the pages of the chosen albums.
func (plan *sourcePlan) deepCutTasks(catalog *cachedCatalog) []fetchTask {
	tasks := make([]fetchTask, 0, len(plan.deepCutAlbums))
	for index, chosen := range plan.deepCutAlbums {
		tasks = append(tasks, fetchTask{name: SourceDeepCuts + ":" + chosen.album.ID, run: func(ctx context.Context) error {
			page, err := catalog.album(ctx, chosen.album.ID)
			if err == nil {
				plan.deepCutPages[index] = &page
			}
			return err
		}})
	}
	return tasks
}

// artistDeepCuts collects the deep cut tracks found per artist, in the order
// the artists first appear.
type artistDeepCuts struct {
	artistIndex int
	tracks      []music.Track
}

// deepCutCandidates proposes, per mined artist, the tracks of the fetched
// albums that are neither played, top songs nor excluded. Each artist's prior
// is scaled by its affinity.
func (plan *sourcePlan) deepCutCandidates(profile *Profile) []candidate {
	candidates := []candidate{}
	for _, found := range plan.deepCutsPerArtist(profile) {
		artistID := plan.artistIDs[found.artistIndex]
		prior := sourcePriors[SourceDeepCuts] * profile.Artists[artistID]
		reason := deepCutsReason(artistID, plan.artistName(found.artistIndex, profile))
		tracks := firstTracks(found.tracks, deepCutTracksPerArtist)
		candidates = append(candidates, trackCandidates(tracks, SourceDeepCuts, prior, reason)...)
	}
	return candidates
}

// deepCutsPerArtist groups the tracks of the fetched albums by artist.
func (plan *sourcePlan) deepCutsPerArtist(profile *Profile) []*artistDeepCuts {
	grouped := []*artistDeepCuts{}
	byArtist := map[int]*artistDeepCuts{}
	for index, chosen := range plan.deepCutAlbums {
		page := plan.deepCutPages[index]
		if page == nil {
			continue
		}
		found, known := byArtist[chosen.artistIndex]
		if !known {
			found = &artistDeepCuts{artistIndex: chosen.artistIndex}
			byArtist[chosen.artistIndex] = found
			grouped = append(grouped, found)
		}
		found.tracks = append(found.tracks, plan.unplayedAlbumTracks(chosen.artistIndex, *page, profile)...)
	}
	return grouped
}

// unplayedAlbumTracks lists up to deepCutTracksPerAlbum tracks of the album
// that were never played, are not among the artist's top songs and may be
// recommended.
func (plan *sourcePlan) unplayedAlbumTracks(artistIndex int, album music.AlbumPage, profile *Profile) []music.Track {
	hits := topSongKeys(plan.artistPages[artistIndex].TopSongs)
	tracks := []music.Track{}
	for _, track := range album.Tracks {
		if len(tracks) >= deepCutTracksPerAlbum {
			break
		}
		if plan.history.tracks[track.VideoID] || hits.contains(track) || profile.excludes(track) {
			continue
		}
		tracks = append(tracks, track)
	}
	return tracks
}

// topSongs identifies an artist's biggest hits by video ID and by title, as
// the same song often exists as an audio track and a music video.
type topSongs struct {
	videoIDs map[string]bool
	titles   map[string]bool
}

// topSongKeys indexes the top songs.
func topSongKeys(songs []music.Track) topSongs {
	hits := topSongs{videoIDs: map[string]bool{}, titles: map[string]bool{}}
	for _, song := range songs {
		hits.videoIDs[song.VideoID] = true
		hits.titles[strings.ToLower(strings.TrimSpace(song.Title))] = true
	}
	return hits
}

// contains reports whether the track is one of the top songs.
func (hits topSongs) contains(track music.Track) bool {
	return hits.videoIDs[track.VideoID] || hits.titles[strings.ToLower(strings.TrimSpace(track.Title))]
}
