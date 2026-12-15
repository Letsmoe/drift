// Package exports reads what other music services hand out without an
// account or API key: Apple Music's privacy export, Deezer's personal data
// spreadsheet and public playlist links, and Last.fm scrobble exports. It only
// parses and fetches; matching to YouTube Music lives in package importer.
//
// The shapes are package spotify's (Track, Playlist, Album, Artist), because
// those are what the importer matches: a Spotify track and an Apple Music
// track are both a title, some artists and an album.
package exports

import (
	"errors"
	"time"

	"github.com/letsmoe/drift/core/spotify"
)

// ErrNoData means a path held nothing the parser knows how to read.
var ErrNoData = errors.New("exports: no library or listening history found")

// Collection is everything an export holds: a library and a listening history.
type Collection struct {
	Library spotify.Library `json:"library"`
	// Plays are the listening history, oldest first.
	Plays []Play `json:"plays"`
}

// Play is one listen of a track.
type Play struct {
	Track    spotify.Track `json:"track"`
	PlayedAt time.Time     `json:"playedAt"`
	// Seconds is how long the track was heard; 0 when the export does not say.
	Seconds int `json:"seconds"`
}

func newLibrary() spotify.Library {
	return spotify.Library{
		LikedTracks: []spotify.Track{},
		Playlists:   []spotify.Playlist{},
		Albums:      []spotify.Album{},
		Artists:     []spotify.Artist{},
		Shows:       []spotify.Show{},
	}
}

func (collection Collection) isEmpty() bool {
	library := collection.Library
	holdsLibrary := len(library.LikedTracks)+len(library.Playlists)+len(library.Albums)+len(library.Artists) > 0
	return !holdsLibrary && len(collection.Plays) == 0
}
