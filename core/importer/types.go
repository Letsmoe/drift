// Package importer brings a library from another service into the local one:
// it matches Spotify, Apple Music, Deezer and Last.fm tracks, albums, artists
// and podcasts to YouTube Music through the catalog, remembers the matches in
// the library, and writes likes, playlists, saved items and listening history.
// Packages spotify and exports supply the source data.
package importer

import (
	"github.com/letsmoe/drift/core/exports"
	"github.com/letsmoe/drift/core/spotify"
)

// Source kinds.
const (
	// SourceExport is a Spotify data export: a zip, a folder or a JSON file.
	SourceExport = "export"
	// SourceURL is the link of a public playlist or album.
	SourceURL = "url"
	// SourceYouTubeAccount is the signed-in YouTube Music account; its items
	// already are YouTube Music items, so nothing is matched.
	SourceYouTubeAccount = "youtube-account"
	// SourceAppleMusic is Apple's privacy export: a zip, a folder or one of its files.
	SourceAppleMusic = "applemusic"
	// SourceDeezer is Deezer's personal data spreadsheet (.xlsx), or a folder or zip holding it.
	SourceDeezer = "deezer"
	// SourceDeezerURL is the link of a public Deezer playlist or album.
	SourceDeezerURL = "deezer-url"
	// SourceLastFM is a Last.fm scrobble export (CSV): only listening history.
	SourceLastFM = "lastfm"
)

// matchSource is the import_match source name of Spotify items, which are
// matched by their Spotify URI. Items of the other services have no URI and
// are matched by their text, so they share textMatchSource.
const (
	matchSource     = "spotify"
	textMatchSource = "text"
)

// Source says where the library data comes from.
type Source struct {
	Kind string `json:"kind"`
	// Location is a file or folder path, or a link for SourceURL and SourceDeezerURL.
	Location string `json:"location"`
}

// PlaylistSummary is one importable playlist.
type PlaylistSummary struct {
	Key        string `json:"key"`
	Name       string `json:"name"`
	TrackCount int    `json:"trackCount"`
}

// Summary counts what a source holds, without any matching.
type Summary struct {
	Liked     int               `json:"liked"`
	Playlists []PlaylistSummary `json:"playlists"`
	Albums    int               `json:"albums"`
	Artists   int               `json:"artists"`
	Shows     int               `json:"shows"`
	// Plays counts the listens of the history the source holds, PlayTracks
	// the different songs among them.
	Plays      int `json:"plays"`
	PlayTracks int `json:"playTracks"`
	// TrackLimit is set when the source shows at most that many tracks per
	// playlist (public links), so a playlist may be longer on Spotify.
	TrackLimit int `json:"trackLimit"`
}

// Options select what Run imports.
type Options struct {
	Liked bool `json:"liked"`
	// Playlists holds the keys of the playlists to import (PlaylistSummary.Key).
	Playlists []string `json:"playlists"`
	Albums    bool     `json:"albums"`
	Artists   bool     `json:"artists"`
	Shows     bool     `json:"shows"`
	// Plays imports the listening history as plays with their own times.
	Plays bool `json:"plays"`
	// PlayTrackLimit keeps the history of the songs listened to most and
	// leaves the rest out, so a huge history needs not be matched whole; 0
	// means all songs.
	PlayTrackLimit int `json:"playTrackLimit"`
	// RetryUnmatched searches again for items an earlier import did not find.
	RetryUnmatched bool `json:"retryUnmatched"`
}

// Progress phases.
const (
	PhaseTracks  = "tracks"
	PhaseAlbums  = "albums"
	PhaseArtists = "artists"
	PhaseShows   = "shows"
	PhaseSaving  = "saving"
)

// Progress reports a running import. Done and Total count the items to
// match across all phases; Current names the item last handled.
type Progress struct {
	Phase   string `json:"phase"`
	Done    int    `json:"done"`
	Total   int    `json:"total"`
	Current string `json:"current"`
}

// CategoryCount is how many items of a category were matched.
type CategoryCount struct {
	Matched   int `json:"matched"`
	Unmatched int `json:"unmatched"`
}

// PlaylistResult is the outcome for one imported playlist.
type PlaylistResult struct {
	Key        string `json:"key"`
	Name       string `json:"name"`
	PlaylistID string `json:"playlistId"`
	Matched    int    `json:"matched"`
	Unmatched  int    `json:"unmatched"`
}

// UnmatchedItem is an item YouTube Music had no match for.
type UnmatchedItem struct {
	// Kind is "track", "album", "artist", "show" or "playlist".
	Kind    string   `json:"kind"`
	Title   string   `json:"title"`
	Artists []string `json:"artists"`
	// Playlist names the playlist a track belongs to; empty for liked tracks and other kinds.
	Playlist string `json:"playlist"`
}

// Result is what an import did.
type Result struct {
	Liked   CategoryCount `json:"liked"`
	Albums  CategoryCount `json:"albums"`
	Artists CategoryCount `json:"artists"`
	Shows   CategoryCount `json:"shows"`
	// Plays counts the songs of the imported history; PlayCount is how many
	// listens of matched songs the history held. A listen the library
	// already had is not added twice.
	Plays     CategoryCount    `json:"plays"`
	PlayCount int              `json:"playCount"`
	Playlists []PlaylistResult `json:"playlists"`
	Unmatched []UnmatchedItem  `json:"unmatched"`
}

// selection is the part of a source library an import acts on.
type selection struct {
	plays     []exports.Play
	liked     []spotify.Track
	playlists []spotify.Playlist
	albums    []spotify.Album
	artists   []spotify.Artist
	shows     []spotify.Show
}
