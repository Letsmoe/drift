package recommend

import (
	"github.com/letsmoe/drift/core/music"
)

// candidates collects the songs of the decade every source found.
func (plan *eraPlan) candidates() []*candidate {
	reason := eraReason(plan.request.Radio)
	pool := newCandidatePool()
	pool.add(plan.minedCandidates(reason)...)
	pool.add(plan.topSongCandidates(reason)...)
	for _, tracks := range plan.radios {
		pool.add(trackCandidates(plan.inDecade(tracks), SourceEraRadio, eraPriorRadio, reason)...)
	}
	for _, tracks := range plan.searches {
		pool.add(trackCandidates(plan.inDecade(tracks), SourceEraSearch, eraPriorSearch, reason)...)
	}
	return pool.list()
}

// minedCandidates are the tracks of the albums read for the decade. Their year
// came from the shelf the album was found on, so they are not checked again.
func (plan *eraPlan) minedCandidates(reason Reason) []candidate {
	candidates := []candidate{}
	for index, album := range plan.mined {
		page := plan.minedPages[index]
		if page == nil {
			continue
		}
		prior := eraPriorSeedArtist
		if album.source == SourceEraRelated {
			prior = eraPriorRelated
		}
		candidates = append(candidates, trackCandidates(tracksOfAlbumPage(*page), album.source, prior, reason)...)
	}
	return candidates
}

// tracksOfAlbumPage returns the album's tracks, each with its album and, when
// the row names none, the album's artists.
func tracksOfAlbumPage(page music.AlbumPage) []music.Track {
	tracks := make([]music.Track, 0, len(page.Tracks))
	for _, track := range page.Tracks {
		if track.Album == nil {
			track.Album = &music.Album{ID: page.ID, Name: page.Title}
		}
		if len(track.Artists) == 0 {
			track.Artists = page.Artists
		}
		tracks = append(tracks, track)
	}
	return tracks
}

// topSongCandidates are the top songs of the seed and related artists that
// were released in the decade.
func (plan *eraPlan) topSongCandidates(reason Reason) []candidate {
	candidates := []candidate{}
	if plan.seedPage != nil {
		songs := plan.inDecade(plan.seedPage.TopSongs)
		candidates = append(candidates, trackCandidates(songs, SourceEraArtist, eraPriorSeedArtist, reason)...)
	}
	for _, page := range plan.relatedPages {
		if page == nil {
			continue
		}
		songs := plan.inDecade(page.TopSongs)
		candidates = append(candidates, trackCandidates(songs, SourceEraRelated, eraPriorRelated, reason)...)
	}
	return candidates
}

// inDecade keeps the tracks whose album is known to be from the decade.
func (plan *eraPlan) inDecade(tracks []music.Track) []music.Track {
	kept := make([]music.Track, 0, len(tracks))
	for _, track := range tracks {
		year := plan.yearOf(albumID(track))
		if year > 0 && EraDecadeOf(year) == plan.request.Radio.Decade {
			kept = append(kept, track)
		}
	}
	return kept
}

// diversifyEra takes the best items while keeping any one artist or album from
// taking over: the seed artist may lead, others get a couple of songs each.
func diversifyEra(items []Item, seed EraSeed, limit int) []music.Track {
	if limit <= 0 {
		limit = eraStartLimit
	}
	artistCounts := map[string]int{}
	albumCounts := map[string]int{}
	tracks := []music.Track{}
	for _, item := range items {
		if len(tracks) == limit {
			break
		}
		artistKey := firstArtistKey(item.Track)
		albumIdentifier := albumID(item.Track)
		if artistCounts[artistKey] >= artistCap(artistKey, seed) || (albumIdentifier != "" && albumCounts[albumIdentifier] >= eraAlbumPerCall) {
			continue
		}
		artistCounts[artistKey]++
		albumCounts[albumIdentifier]++
		tracks = append(tracks, item.Track)
	}
	return tracks
}

// firstArtistKey identifies a track's first artist by ID, or by name when
// YouTube does not link them.
func firstArtistKey(track music.Track) string {
	if len(track.Artists) == 0 {
		return ""
	}
	if track.Artists[0].ID != "" {
		return track.Artists[0].ID
	}
	return track.Artists[0].Name
}

// artistCap is how many songs of the artist one call may return.
func artistCap(artistKey string, seed EraSeed) int {
	if seed.Kind == EraSeedArtist && artistKey == seed.ID {
		return eraSeedArtistPerCall
	}
	return eraOtherArtistPerCall
}
