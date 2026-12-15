package exports

import (
	"slices"
	"strconv"
	"strings"
	"time"

	"github.com/letsmoe/drift/core/spotify"
)

const (
	appleLibraryKey    = "applemusic:library"
	appleLibraryName   = "Apple Music library"
	applePlaylistKey   = "applemusic:playlist:"
	appleDayStartHour  = 12
	appleMaxDailyPlays = 100
	appleMinPlaySecs   = 60
	appleDefaultSecs   = 180
)

type appleFileKind int

const (
	appleOtherFile appleFileKind = iota
	appleLibraryTracksFile
	appleLibraryPlaylistsFile
	appleLikesFile
	appleDailyTracksFile
)

// classifyAppleFile recognises the files of the Apple Media Services export
// by name. Apple has no published schema, so the names are matched loosely:
// "Apple Music Library Tracks.json" and "Apple Music - Library Tracks.json"
// are the same file.
func classifyAppleFile(name string) appleFileKind {
	lowered := strings.ToLower(name)
	isJSON := strings.HasSuffix(lowered, ".json")
	isCSV := strings.HasSuffix(lowered, ".csv")
	switch {
	case isJSON && strings.Contains(lowered, "library tracks"):
		return appleLibraryTracksFile
	case isJSON && strings.Contains(lowered, "library playlists"):
		return appleLibraryPlaylistsFile
	case isCSV && strings.Contains(lowered, "likes and dislikes"):
		return appleLikesFile
	case isCSV && strings.Contains(lowered, "play history daily tracks"):
		return appleDailyTracksFile
	default:
		return appleOtherFile
	}
}

func isAppleFile(name string) bool {
	return classifyAppleFile(name) != appleOtherFile
}

// appleLibraryTrack is a track of the library file with every identifier a
// playlist may use to point at it.
type appleLibraryTrack struct {
	identifiers  []string
	track        spotify.Track
	playlistOnly bool
}

// ParseAppleMusic reads Apple's privacy export ("Apple Media Services
// information" from privacy.apple.com): a zip (also a zip holding zips), the
// extracted folder, or one of its files. It reads the library tracks (as one
// playlist), the library playlists, loved songs and the daily play history.
func ParseAppleMusic(path string) (Collection, error) {
	files, err := readFiles(path, isAppleFile)
	if err != nil {
		return Collection{}, err
	}
	collection := Collection{Library: newLibrary(), Plays: []Play{}}
	libraryTracks := []appleLibraryTrack{}
	for _, file := range files {
		if classifyAppleFile(file.name) == appleLibraryTracksFile {
			libraryTracks = append(libraryTracks, parseAppleLibraryTracks(file.data)...)
		}
	}
	addAppleLibrary(&collection, libraryTracks)
	for _, file := range files {
		addAppleFile(&collection, file, libraryTracks)
	}
	slices.SortStableFunc(collection.Plays, comparePlays)
	if collection.isEmpty() {
		return Collection{}, ErrNoData
	}
	return collection, nil
}

func addAppleFile(collection *Collection, file namedFile, libraryTracks []appleLibraryTrack) {
	switch classifyAppleFile(file.name) {
	case appleLibraryPlaylistsFile:
		addApplePlaylists(collection, file.data, libraryTracks)
	case appleLikesFile:
		collection.Library.LikedTracks = append(collection.Library.LikedTracks, parseAppleLikes(file.data)...)
	case appleDailyTracksFile:
		collection.Plays = append(collection.Plays, parseAppleDailyTracks(file.data)...)
	case appleOtherFile, appleLibraryTracksFile:
	}
}

func comparePlays(left, right Play) int {
	return left.PlayedAt.Compare(right.PlayedAt)
}

func parseAppleLibraryTracks(data []byte) []appleLibraryTrack {
	tracks := []appleLibraryTrack{}
	for _, object := range decodeObjects(data) {
		track, found := appleTrackOf(object)
		if found {
			tracks = append(tracks, track)
		}
	}
	return tracks
}

func appleTrackOf(object looseObject) (appleLibraryTrack, bool) {
	title := object.text("title", "name", "songname", "trackname")
	if title == "" {
		return appleLibraryTrack{}, false
	}
	artist := object.text("artist", "artistname", "albumartist")
	track := spotify.Track{
		Title:          title,
		Artists:        splitSingleArtist(artist),
		Album:          object.text("album", "albumname"),
		DurationMillis: appleDurationMillis(object.number("trackduration", "duration", "totaltime")),
	}
	identifiers := nonEmpty(
		object.text("trackidentifier"), object.text("applemusictrackidentifier"),
		object.text("purchasedtrackidentifier"), object.text("tagmatchedtrackidentifier"),
	)
	return appleLibraryTrack{identifiers: identifiers, track: track, playlistOnly: object.flag("playlistonlytrack")}, true
}

// appleDurationMillis takes the duration as milliseconds; a value under a
// thousand cannot be a song in milliseconds, so it is read as seconds.
func appleDurationMillis(value int) int {
	if value > 0 && value < 1000 {
		return value * 1000
	}
	return value
}

func nonEmpty(values ...string) []string {
	kept := []string{}
	for _, value := range values {
		if value != "" {
			kept = append(kept, value)
		}
	}
	return kept
}

func splitSingleArtist(artist string) []string {
	if artist == "" {
		return []string{}
	}
	return []string{artist}
}

// addAppleLibrary offers the library tracks as one playlist; a library of
// thousands of songs is a poor thing to like all at once.
func addAppleLibrary(collection *Collection, libraryTracks []appleLibraryTrack) {
	tracks := []spotify.Track{}
	for _, entry := range libraryTracks {
		if !entry.playlistOnly {
			tracks = append(tracks, entry.track)
		}
	}
	if len(tracks) == 0 {
		return
	}
	collection.Library.Playlists = append(collection.Library.Playlists, spotify.Playlist{
		Key: appleLibraryKey, Name: appleLibraryName, Tracks: tracks,
	})
}

// addApplePlaylists adds the playlists whose items resolve to library tracks.
// "Playlist Item Identifiers" are track identifiers, so without the library
// file a playlist has nothing to show.
func addApplePlaylists(collection *Collection, data []byte, libraryTracks []appleLibraryTrack) {
	byIdentifier := map[string]spotify.Track{}
	for _, entry := range libraryTracks {
		for _, identifier := range entry.identifiers {
			byIdentifier[identifier] = entry.track
		}
	}
	for index, object := range decodeObjects(data) {
		playlist, found := applePlaylistOf(object, index, byIdentifier)
		if found {
			collection.Library.Playlists = append(collection.Library.Playlists, playlist)
		}
	}
}

func applePlaylistOf(object looseObject, index int, byIdentifier map[string]spotify.Track) (spotify.Playlist, bool) {
	name := object.text("title", "name")
	if name == "" {
		return spotify.Playlist{}, false
	}
	tracks := []spotify.Track{}
	for _, identifier := range playlistItemIdentifiers(object["playlistitemidentifiers"]) {
		track, known := byIdentifier[identifier]
		if known {
			tracks = append(tracks, track)
		}
	}
	if len(tracks) == 0 {
		return spotify.Playlist{}, false
	}
	return spotify.Playlist{
		Key:         applePlaylistKey + applePlaylistID(object, index),
		Name:        name,
		Description: object.text("description"),
		Tracks:      tracks,
	}, true
}

func applePlaylistID(object looseObject, index int) string {
	identifier := object.text("containeridentifier", "publicplaylistidentifier")
	if identifier != "" {
		return identifier
	}
	return "#" + strconv.Itoa(index)
}

// playlistItemIdentifiers accepts a list of numbers, strings or objects
// holding a track identifier.
func playlistItemIdentifiers(value any) []string {
	items, isList := value.([]any)
	if !isList {
		return nil
	}
	identifiers := make([]string, 0, len(items))
	for _, item := range items {
		identifier := itemIdentifier(item)
		if identifier != "" {
			identifiers = append(identifiers, identifier)
		}
	}
	return identifiers
}

func itemIdentifier(item any) string {
	raw, isObject := item.(map[string]any)
	if isObject {
		return newLooseObject(raw).text("trackidentifier", "identifier", "id")
	}
	return scalarText(item)
}

// parseAppleLikes reads "Apple Music Likes and Dislikes.csv": "Item
// Description" is "Artist - Item". The file lists dislikes too, so only rows
// whose preference column says loved or liked count; without such a column
// nothing is taken.
func parseAppleLikes(data []byte) []spotify.Track {
	likes := parseCSVTable(data)
	tracks := []spotify.Track{}
	if !likes.has("item description") {
		return tracks
	}
	preferenceColumn := preferenceColumnOf(likes)
	if preferenceColumn == "" {
		return tracks
	}
	for _, row := range likes.rows {
		track, found := appleLikedTrackOf(likes, row, preferenceColumn)
		if found {
			tracks = append(tracks, track)
		}
	}
	return tracks
}

func preferenceColumnOf(likes table) string {
	for name := range likes.columns {
		if name == "item description" {
			continue
		}
		for _, hint := range []string{"preference", "favorite", "favourite", "like", "rating"} {
			if strings.Contains(name, hint) {
				return name
			}
		}
	}
	return ""
}

func appleLikedTrackOf(likes table, row []string, preferenceColumn string) (spotify.Track, bool) {
	if !isPositivePreference(likes.value(row, preferenceColumn)) {
		return spotify.Track{}, false
	}
	artist, title, found := splitArtistAndTitle(likes.value(row, "item description"))
	if !found {
		return spotify.Track{}, false
	}
	return spotify.Track{Title: title, Artists: splitSingleArtist(artist)}, true
}

func isPositivePreference(value string) bool {
	lowered := strings.ToLower(value)
	if strings.Contains(lowered, "dislike") || strings.Contains(lowered, "not_") {
		return false
	}
	for _, hint := range []string{"love", "like", "favorite", "favourite"} {
		if strings.Contains(lowered, hint) {
			return true
		}
	}
	return false
}

// splitArtistAndTitle splits "Artist - Title" at the first " - ".
func splitArtistAndTitle(description string) (artist, title string, found bool) {
	artist, title, found = strings.Cut(description, " - ")
	artist = strings.TrimSpace(artist)
	title = strings.TrimSpace(title)
	if !found || artist == "" || title == "" || title == "N/A" {
		return "", "", false
	}
	return artist, title, true
}

// parseAppleDailyTracks turns "Apple Music - Play History Daily Tracks.csv"
// (one row per track and day, with a play count) into plays. The file has
// no time of day, so a day's plays start at noon UTC, one after another.
func parseAppleDailyTracks(data []byte) []Play {
	history := parseCSVTable(data)
	plays := []Play{}
	if !history.has("track description") || !history.has("date played") {
		return plays
	}
	for _, row := range history.rows {
		plays = append(plays, appleDailyPlaysOf(history, row)...)
	}
	return plays
}

func appleDailyPlaysOf(history table, row []string) []Play {
	artist, title, found := splitArtistAndTitle(history.value(row, "track description"))
	day, hasDay := parseLooseTime(history.value(row, "date played"))
	if !found || !hasDay {
		return nil
	}
	count := min(max(parseCount(history.value(row, "play count")), 1), appleMaxDailyPlays)
	seconds := averagePlaySeconds(history.value(row, "play duration milliseconds"), count)
	track := spotify.Track{Title: title, Artists: splitSingleArtist(artist)}
	start := time.Date(day.Year(), day.Month(), day.Day(), appleDayStartHour, 0, 0, 0, time.UTC)
	spacing := time.Duration(max(seconds, appleMinPlaySecs)) * time.Second
	plays := make([]Play, 0, count)
	for index := range count {
		plays = append(plays, Play{Track: track, PlayedAt: start.Add(time.Duration(index) * spacing), Seconds: seconds})
	}
	return plays
}

func parseCount(text string) int {
	count, err := strconv.Atoi(text)
	if err != nil || count < 0 {
		return 0
	}
	return count
}

// averagePlaySeconds is the day's listening time per play, a default when the
// file does not say.
func averagePlaySeconds(totalMillis string, count int) int {
	total := parseCount(totalMillis)
	if total <= 0 {
		return appleDefaultSecs
	}
	return max(total/1000/count, 1)
}
