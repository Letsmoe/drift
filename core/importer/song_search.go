package importer

import (
	"context"
	"regexp"
	"strings"

	"github.com/letsmoe/drift/core/music"
	"github.com/letsmoe/drift/core/spotify"
)

// findSong looks for the song until something scores above songThreshold, so
// only a miss pays for more than the first catalog call: the title as written
// with the first artist, the same without accents, the artist first, and last
// the unfiltered search, where songs that exist only as a video or inside a
// single show up.
func findSong(ctx context.Context, catalog Catalog, track spotify.Track) (found, error) {
	creator := ""
	if len(track.Artists) > 0 {
		creator = track.Artists[0]
	}
	queries := songQueries(track.Title, creator)
	for _, query := range queries {
		candidates, err := catalog.SearchSongs(ctx, query)
		if err != nil {
			return found{}, err
		}
		best := bestSong(track, candidates)
		if best.targetID != "" {
			return best, nil
		}
	}
	results, err := catalog.Search(ctx, queries[0])
	if err != nil {
		return found{}, err
	}
	return bestSong(track, tracksOfResults(results)), nil
}

// songQueries lists the song searches in the order they are tried. YouTube
// Music's search is picky: "milk honey" does not find "Milk & Honey", a remix
// is only found with its version words, and accents can hide a song, so the
// first query keeps the title as written (minus featuring credits).
func songQueries(title, creator string) []string {
	readable := readableTitle(title)
	queries := []string{strings.TrimSpace(readable + " " + creator)}
	queries = appendQuery(queries, foldAccents(queries[0]))
	if creator != "" {
		queries = appendQuery(queries, foldAccents(creator+" "+readable))
	}
	return queries
}

func appendQuery(queries []string, query string) []string {
	for _, existing := range queries {
		if existing == query {
			return queries
		}
	}
	return append(queries, query)
}

// bestSong keeps the best candidate above the threshold.
func bestSong(wanted spotify.Track, candidates []music.Track) found {
	var best found
	for index := range candidates {
		score := scoreSong(wanted, candidates[index])
		if score >= songThreshold && score > best.score {
			best = found{targetID: candidates[index].VideoID, score: score, track: &candidates[index]}
		}
	}
	return best
}

// tracksOfResults collects the playable songs and videos of an unfiltered
// search. A video's channel may be linked in no way but its subtitle line
// ("Wake Owl • 316K plays"), so a track without artists reads them from there.
func tracksOfResults(results music.SearchResults) []music.Track {
	tracks := []music.Track{}
	for _, shelf := range results.Shelves {
		for _, item := range shelf.Items {
			if item.Kind != music.ItemKindSong || item.Track == nil || item.Track.VideoID == "" {
				continue
			}
			track := *item.Track
			if len(track.Artists) == 0 {
				track.Artists = artistsOfSubtitle(item.Subtitle)
			}
			tracks = append(tracks, track)
		}
	}
	return tracks
}

var subtitleCountPattern = regexp.MustCompile(`^(?:[\d.,]+[KMB]? (?:plays?|views?)|\d+(?::\d+)+)$`)

// artistsOfSubtitle reads the first segment of a subtitle as the artist unless
// it is a play count or a duration.
func artistsOfSubtitle(subtitle string) []music.Artist {
	first, _, _ := strings.Cut(subtitle, " • ")
	first = strings.TrimSpace(first)
	if first == "" || subtitleCountPattern.MatchString(first) {
		return []music.Artist{}
	}
	return []music.Artist{{Name: first}}
}
