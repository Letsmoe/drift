package exports

import (
	"bytes"
	"slices"
	"strconv"
	"strings"
	"time"

	"github.com/letsmoe/drift/core/spotify"
)

var (
	lastFMArtistColumns = []string{"artist", "artist name"}
	lastFMAlbumColumns  = []string{"album", "album name"}
	lastFMTrackColumns  = []string{"track", "track name", "title", "song", "name"}
	lastFMUnixColumns   = []string{"uts", "unix", "unix timestamp"}
	lastFMDateColumns   = []string{"utc_time", "date", "timestamp", "datetime", "time", "scrobbled at"}
)

// lastFMUnknownDate is the moment some exporters give scrobbles whose time
// Last.fm lost, followed by the next seconds for repeats.
var (
	lastFMUnknownDateStart = time.Date(2005, time.February, 13, 10, 20, 0, 0, time.UTC)
	lastFMUnknownDateEnd   = lastFMUnknownDateStart.Add(time.Hour)
)

func isLastFMFile(name string) bool {
	return strings.HasSuffix(strings.ToLower(name), ".csv")
}

// ParseScrobbles reads a Last.fm scrobble export as CSV (a file, a folder or a
// zip): lastfm.ghan.nl's, with the header uts, utc_time, artist, album, track
// and the MusicBrainz IDs, or benjaminbenben's lastfm-to-csv, with no header
// and the columns artist, album, track, date. Each scrobble is one play.
func ParseScrobbles(path string) (Collection, error) {
	files, err := readFiles(path, isLastFMFile)
	if err != nil {
		return Collection{}, err
	}
	collection := Collection{Library: newLibrary(), Plays: []Play{}}
	for _, file := range files {
		if isLastFMFile(file.name) {
			collection.Plays = append(collection.Plays, scrobblesOf(parseScrobbleTable(file.data))...)
		}
	}
	slices.SortStableFunc(collection.Plays, comparePlays)
	if collection.isEmpty() {
		return Collection{}, ErrNoData
	}
	return collection, nil
}

// parseScrobbleTable gives the CSV a header when it has none.
func parseScrobbleTable(data []byte) table {
	scrobbles := parseCSVTable(data)
	if scrobbles.has(lastFMArtistColumns...) && scrobbles.has(lastFMTrackColumns...) {
		return scrobbles
	}
	return headerlessScrobbles(data)
}

// headerlessScrobbles reads a CSV with no header as artist, album, track, date.
// parseCSVTable took its first row for a header, so it is read again whole.
func headerlessScrobbles(data []byte) table {
	header := []byte("artist,album,track,date\n")
	return parseCSVTable(append(header, bytes.TrimPrefix(data, utf8ByteOrderMark)...))
}

func scrobblesOf(scrobbles table) []Play {
	plays := []Play{}
	for _, row := range scrobbles.rows {
		play, found := scrobbleOf(scrobbles, row)
		if found {
			plays = append(plays, play)
		}
	}
	return plays
}

func scrobbleOf(scrobbles table, row []string) (Play, bool) {
	title := scrobbles.value(row, lastFMTrackColumns...)
	artist := scrobbles.value(row, lastFMArtistColumns...)
	playedAt, hasTime := scrobbleTime(scrobbles, row)
	if title == "" || artist == "" || !hasTime || isUnknownScrobbleTime(playedAt) {
		return Play{}, false
	}
	track := spotify.Track{Title: title, Artists: []string{artist}, Album: scrobbles.value(row, lastFMAlbumColumns...)}
	return Play{Track: track, PlayedAt: playedAt}, true
}

// scrobbleTime prefers the exact Unix time over the readable one, which is
// only exact to the minute.
func scrobbleTime(scrobbles table, row []string) (time.Time, bool) {
	seconds, err := strconv.ParseInt(scrobbles.value(row, lastFMUnixColumns...), 10, 64)
	if err == nil && seconds > 0 {
		return time.Unix(seconds, 0).UTC(), true
	}
	return parseLooseTime(scrobbles.value(row, lastFMDateColumns...))
}

func isUnknownScrobbleTime(playedAt time.Time) bool {
	return !playedAt.Before(lastFMUnknownDateStart) && playedAt.Before(lastFMUnknownDateEnd)
}
