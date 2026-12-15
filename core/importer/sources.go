package importer

import (
	"context"
	"fmt"

	"github.com/letsmoe/drift/core/exports"
	"github.com/letsmoe/drift/core/spotify"
)

// playOriginPrefix marks plays that came from an imported history. Plays with
// an origin are left out of the install's own day logs (see library.OwnPlays),
// and a re-import recognises its own plays by origin, start time and song.
const playOriginPrefix = "import:"

// sourceProfile names where an import keeps what it matched and wrote.
type sourceProfile struct {
	// matchSource is the import_match source of the source's items.
	matchSource string
	// playlistSource is the import_playlist source of its playlists.
	playlistSource string
	// playOrigin is the origin of the plays it writes.
	playOrigin string
}

func profileFor(kind string) (sourceProfile, error) {
	switch kind {
	case SourceExport, SourceURL:
		return sourceProfile{matchSource: matchSource, playlistSource: matchSource}, nil
	case SourceAppleMusic:
		return textProfile("applemusic"), nil
	case SourceDeezer, SourceDeezerURL:
		return textProfile("deezer"), nil
	case SourceLastFM:
		return textProfile("lastfm"), nil
	default:
		return sourceProfile{}, fmt.Errorf("%w: %q", ErrUnknownSource, kind)
	}
}

func textProfile(service string) sourceProfile {
	return sourceProfile{matchSource: textMatchSource, playlistSource: service, playOrigin: playOriginPrefix + service}
}

// load reads a source. The Spotify sources have no history, so their
// collections hold none.
func (importer *Importer) load(ctx context.Context, source Source) (exports.Collection, error) {
	switch source.Kind {
	case SourceExport:
		return libraryOnly(spotify.ParseExport(source.Location))
	case SourceURL:
		return libraryOnly(importer.fetcher.Fetch(ctx, source.Location))
	case SourceAppleMusic:
		return exports.ParseAppleMusic(source.Location)
	case SourceDeezer:
		return exports.ParseDeezer(source.Location)
	case SourceDeezerURL:
		return importer.deezer.Fetch(ctx, source.Location)
	case SourceLastFM:
		return exports.ParseScrobbles(source.Location)
	default:
		return exports.Collection{}, fmt.Errorf("%w: %q", ErrUnknownSource, source.Kind)
	}
}

func libraryOnly(library spotify.Library, err error) (exports.Collection, error) {
	if err != nil {
		return exports.Collection{}, err
	}
	return exports.Collection{Library: library, Plays: []exports.Play{}}, nil
}
