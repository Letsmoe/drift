package exports

import (
	"regexp"
	"slices"
	"strconv"
	"strings"

	"github.com/letsmoe/drift/core/spotify"
)

const (
	deezerPlaylistKeyPrefix = "deezer:playlist:"
	leadingDigits           = "0123456789"
)

var deezerLinkPattern = regexp.MustCompile(`deezer\.com/(?:[a-z]{2}(?:-[a-z]{2})?/)?(track|album|playlist|artist)/(\d+)`)

// Column names of Deezer's personal data spreadsheet, with the French ones.
var (
	deezerTitleColumns    = []string{"song title", "title", "titre du morceau"}
	deezerArtistsColumns  = []string{"artists", "artist", "artiste", "artistes"}
	deezerAlbumColumns    = []string{"album title", "album", "titre de l'album"}
	deezerTimeColumns     = []string{"listening time", "durée d'écoute"}
	deezerDateColumns     = []string{"date", "date d'écoute"}
	deezerArtistNameNames = []string{"artist name", "artist", "name"}
)

type deezerSheetKind int

const (
	deezerOtherSheet deezerSheetKind = iota
	deezerFavoriteSongs
	deezerFavoriteAlbums
	deezerFavoriteArtists
	deezerCreatedPlaylists
	deezerListeningHistory
)

// classifyDeezerSheet reads a sheet's kind from its name. Deezer numbers
// them ("8_favoriteSong"), newer exports may not, so the number is ignored.
func classifyDeezerSheet(name string) deezerSheetKind {
	switch strings.TrimLeft(normalizeKey(name), leadingDigits) {
	case "favoritesong", "favouritesong":
		return deezerFavoriteSongs
	case "favoritealbum", "favouritealbum":
		return deezerFavoriteAlbums
	case "favoriteartist", "favouriteartist":
		return deezerFavoriteArtists
	case "playlistcreated":
		return deezerCreatedPlaylists
	case "listeninghistory":
		return deezerListeningHistory
	default:
		return deezerOtherSheet
	}
}

func isDeezerWorkbookName(name string) bool {
	return strings.HasSuffix(strings.ToLower(name), ".xlsx")
}

// ParseDeezer reads Deezer's personal data download (deezer-data_….xlsx, from
// Account settings, Privacy settings), as the file itself, a folder or a zip
// holding it. It reads favourite songs, albums and artists, the playlists
// the user created and the listening history; the account's own sheets are
// never opened.
func ParseDeezer(path string) (Collection, error) {
	files, err := readFiles(path, isDeezerWorkbookName)
	if err != nil {
		return Collection{}, err
	}
	collection := Collection{Library: newLibrary(), Plays: []Play{}}
	for _, file := range files {
		if !isDeezerWorkbookName(file.name) {
			continue
		}
		err = addDeezerWorkbook(&collection, file.data)
		if err != nil {
			return Collection{}, err
		}
	}
	slices.SortStableFunc(collection.Plays, comparePlays)
	if collection.isEmpty() {
		return Collection{}, ErrNoData
	}
	return collection, nil
}

func addDeezerWorkbook(collection *Collection, data []byte) error {
	sheets, err := readWorkbook(data, func(name string) bool { return classifyDeezerSheet(name) != deezerOtherSheet })
	if err != nil {
		return err
	}
	for _, source := range sheets {
		addDeezerSheet(collection, classifyDeezerSheet(source.name), source.asTable())
	}
	return nil
}

func addDeezerSheet(collection *Collection, kind deezerSheetKind, rows table) {
	library := &collection.Library
	switch kind {
	case deezerFavoriteSongs:
		library.LikedTracks = append(library.LikedTracks, deezerTracksOf(rows)...)
	case deezerFavoriteAlbums:
		library.Albums = append(library.Albums, deezerAlbumsOf(rows)...)
	case deezerFavoriteArtists:
		library.Artists = append(library.Artists, deezerArtistsOf(rows)...)
	case deezerCreatedPlaylists:
		library.Playlists = append(library.Playlists, deezerPlaylistsOf(rows)...)
	case deezerListeningHistory:
		collection.Plays = append(collection.Plays, deezerPlaysOf(rows)...)
	case deezerOtherSheet:
	}
}

func deezerTrackOf(rows table, row []string) (spotify.Track, bool) {
	title := rows.value(row, deezerTitleColumns...)
	if title == "" {
		return spotify.Track{}, false
	}
	return spotify.Track{
		Title:   title,
		Artists: splitNames(rows.value(row, deezerArtistsColumns...)),
		Album:   rows.value(row, deezerAlbumColumns...),
	}, true
}

func deezerTracksOf(rows table) []spotify.Track {
	tracks := []spotify.Track{}
	for _, row := range rows.rows {
		track, found := deezerTrackOf(rows, row)
		if found {
			tracks = append(tracks, track)
		}
	}
	return tracks
}

func deezerAlbumsOf(rows table) []spotify.Album {
	albums := []spotify.Album{}
	for _, row := range rows.rows {
		title := rows.value(row, deezerAlbumColumns...)
		if title == "" {
			continue
		}
		names := splitNames(rows.value(row, deezerArtistsColumns...))
		albums = append(albums, spotify.Album{Title: title, Artist: firstOrEmpty(names)})
	}
	return albums
}

func deezerArtistsOf(rows table) []spotify.Artist {
	artists := []spotify.Artist{}
	for _, row := range rows.rows {
		name := rows.value(row, deezerArtistNameNames...)
		if name != "" {
			artists = append(artists, spotify.Artist{Name: name})
		}
	}
	return artists
}

func firstOrEmpty(names []string) string {
	if len(names) == 0 {
		return ""
	}
	return names[0]
}

// deezerPlaylistsOf groups the rows of "playlistCreated", one row per track,
// by playlist link, so two playlists with one name stay two.
func deezerPlaylistsOf(rows table) []spotify.Playlist {
	playlists := []spotify.Playlist{}
	positions := map[string]int{}
	for _, row := range rows.rows {
		name := rows.value(row, "playlist title")
		track, found := deezerTrackOf(rows, row)
		if name == "" || !found {
			continue
		}
		key := deezerPlaylistKey(rows.value(row, "playlist link"), name)
		position, known := positions[key]
		if !known {
			position = len(playlists)
			positions[key] = position
			playlists = append(playlists, spotify.Playlist{Key: key, Name: name, Tracks: []spotify.Track{}})
		}
		playlists[position].Tracks = append(playlists[position].Tracks, track)
	}
	return playlists
}

// deezerPlaylistKey is the playlist's Deezer ID from its link, so importing a
// public link and the spreadsheet of the same playlist lands in one playlist.
func deezerPlaylistKey(link, name string) string {
	match := deezerLinkPattern.FindStringSubmatch(link)
	if match != nil && match[1] == "playlist" {
		return deezerPlaylistKeyPrefix + match[2]
	}
	return deezerPlaylistKeyPrefix + "name:" + name
}

func deezerPlaysOf(rows table) []Play {
	plays := []Play{}
	for _, row := range rows.rows {
		track, found := deezerTrackOf(rows, row)
		playedAt, hasDate := parseLooseTime(rows.value(row, deezerDateColumns...))
		if !found || !hasDate {
			continue
		}
		plays = append(plays, Play{Track: track, PlayedAt: playedAt, Seconds: deezerListenedSeconds(rows.value(row, deezerTimeColumns...))})
	}
	return plays
}

// deezerListenedSeconds is 0 for the -1 Deezer writes when it did not record a time.
func deezerListenedSeconds(text string) int {
	seconds, err := strconv.Atoi(text)
	if err != nil || seconds < 0 {
		return 0
	}
	return seconds
}
