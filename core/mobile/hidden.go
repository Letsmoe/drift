package mobile

import (
	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
)

// HideSong hides a song (music.Track JSON): it is never recommended again, the
// queue skips it and smart downloads and smart playlists leave it out. It
// still shows in searches and on pages, and playing it on purpose works.
func (core *Core) HideSong(trackJSON string) error {
	var track music.Track
	err := decode(trackJSON, &track)
	if err != nil {
		return err
	}
	lib, err := core.requireLibrary()
	if err != nil {
		return err
	}
	// The cached metadata is what the Hidden page lists the song with.
	err = lib.SaveTracks(core.ctx, []music.Track{track}, music.ItemKindSong)
	if err != nil {
		return err
	}
	return core.hide(library.BlockTrack, track.VideoID, track.Title)
}

// HideArtist hides an artist (browse ID) with every song of theirs, featured ones included.
func (core *Core) HideArtist(artistID, name string) error {
	return core.hide(library.BlockArtist, artistID, name)
}

// UnhideSong takes a hidden song back.
func (core *Core) UnhideSong(videoID string) error {
	return core.unhide(library.BlockTrack, videoID)
}

// UnhideArtist takes a hidden artist back.
func (core *Core) UnhideArtist(artistID string) error {
	return core.unhide(library.BlockArtist, artistID)
}

// HiddenItems returns the hidden songs and artists as library.HiddenItems JSON, the newest first.
func (core *Core) HiddenItems() (string, error) {
	lib, err := core.requireLibrary()
	if err != nil {
		return "", err
	}
	items, err := lib.HiddenItems(core.ctx)
	return encodeResult(items, err)
}

func (core *Core) hide(kind library.BlockKind, id, name string) error {
	lib, err := core.requireLibrary()
	if err != nil {
		return err
	}
	err = lib.BlockRecommendation(core.ctx, kind, id, name)
	if err != nil {
		return err
	}
	return core.applyHidden()
}

func (core *Core) unhide(kind library.BlockKind, id string) error {
	lib, err := core.requireLibrary()
	if err != nil {
		return err
	}
	err = lib.UnblockRecommendation(core.ctx, kind, id)
	if err != nil {
		return err
	}
	return core.applyHidden()
}

// applyHidden makes the running parts follow the hidden choice: the memoized
// feed drops hidden tracks and the queue marks them and drops hidden suggestions.
func (core *Core) applyHidden() error {
	if core.engine != nil {
		err := core.engine.ApplyExclusions(core.ctx)
		if err != nil {
			return err
		}
	}
	core.queue.ApplyHidden()
	return nil
}

// isTrackHidden is the queue's test for entries it must step over.
func (core *Core) isTrackHidden(track music.Track) bool {
	if core.library == nil {
		return false
	}
	return core.library.IsHidden(track)
}

// withoutHidden drops hidden songs from tracks that come from the catalog,
// except the one the user asked for on purpose (a radio's own seed).
func (core *Core) withoutHidden(tracks []music.Track, askedFor string) []music.Track {
	kept := make([]music.Track, 0, len(tracks))
	for _, track := range tracks {
		if track.VideoID == askedFor || !core.isTrackHidden(track) {
			kept = append(kept, track)
		}
	}
	return kept
}
