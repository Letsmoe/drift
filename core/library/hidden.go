package library

import (
	"context"
	"fmt"
	"time"

	"github.com/letsmoe/drift/core/music"
)

// HiddenSet is the songs (video IDs) and artists (browse IDs) the user hid: the
// track and artist kinds of the recommendation blocks. A song counts as hidden
// when it is listed or when any of its artists, featured ones included, is.
type HiddenSet struct {
	songs   map[string]bool
	artists map[string]bool
}

// Contains reports whether track is hidden itself or through one of its artists.
func (set HiddenSet) Contains(track music.Track) bool {
	if set.songs[track.VideoID] {
		return true
	}
	for _, artist := range track.Artists {
		if artist.ID != "" && set.artists[artist.ID] {
			return true
		}
	}
	return false
}

// HiddenSong is a hidden song with what the library knows about it.
type HiddenSong struct {
	// Track is the cached metadata; it only carries the video ID and the title
	// the song was hidden under when the library never saw the track.
	Track     music.Track `json:"track"`
	CreatedAt time.Time   `json:"createdAt"`
}

// HiddenArtist is a hidden artist.
type HiddenArtist struct {
	ID        string    `json:"id"`
	Name      string    `json:"name"`
	CreatedAt time.Time `json:"createdAt"`
}

// HiddenItems lists everything hidden, the newest first, for the page that undoes it.
type HiddenItems struct {
	Songs   []HiddenSong   `json:"songs"`
	Artists []HiddenArtist `json:"artists"`
}

// HiddenSet reads the hidden songs and artists.
func (library *Library) HiddenSet(ctx context.Context) (HiddenSet, error) {
	blocks, err := library.RecommendationBlocks(ctx)
	if err != nil {
		return HiddenSet{}, err
	}
	set := HiddenSet{songs: map[string]bool{}, artists: map[string]bool{}}
	for _, block := range blocks {
		switch block.Kind {
		case BlockTrack:
			set.songs[block.ID] = true
		case BlockArtist:
			set.artists[block.ID] = true
		case BlockPodcast:
			// Podcast shows are not part of hiding.
		}
	}
	return set, nil
}

// IsHidden reports whether track is hidden. It answers from memory, so the
// queue can ask for every entry; a library that cannot be read hides nothing.
func (library *Library) IsHidden(track music.Track) bool {
	set, err := library.cachedHiddenSet()
	if err != nil {
		return false
	}
	return set.Contains(track)
}

func (library *Library) cachedHiddenSet() (HiddenSet, error) {
	library.hiddenMutex.Lock()
	defer library.hiddenMutex.Unlock()
	if library.hidden != nil {
		return *library.hidden, nil
	}
	set, err := library.HiddenSet(context.Background())
	if err != nil {
		return HiddenSet{}, err
	}
	library.hidden = &set
	return set, nil
}

// forgetHiddenSet drops the remembered set after any change to the blocks.
func (library *Library) forgetHiddenSet() {
	library.hiddenMutex.Lock()
	defer library.hiddenMutex.Unlock()
	library.hidden = nil
}

// HiddenItems lists the hidden songs and artists, the newest first.
func (library *Library) HiddenItems(ctx context.Context) (HiddenItems, error) {
	blocks, err := library.RecommendationBlocks(ctx)
	if err != nil {
		return HiddenItems{}, err
	}
	items := HiddenItems{Songs: []HiddenSong{}, Artists: []HiddenArtist{}}
	var videoIDs []string
	for _, block := range blocks {
		switch block.Kind {
		case BlockTrack:
			videoIDs = append(videoIDs, block.ID)
		case BlockArtist:
			items.Artists = append(items.Artists, HiddenArtist{ID: block.ID, Name: block.Name, CreatedAt: block.CreatedAt})
		case BlockPodcast:
			// Podcast shows are not part of hiding.
		}
	}
	known, err := library.Tracks(ctx, videoIDs)
	if err != nil {
		return HiddenItems{}, fmt.Errorf("library: hidden songs: %w", err)
	}
	for _, block := range blocks {
		if block.Kind != BlockTrack {
			continue
		}
		track, found := known[block.ID]
		if !found {
			track = music.Track{VideoID: block.ID, Title: block.Name}
		}
		items.Songs = append(items.Songs, HiddenSong{Track: track, CreatedAt: block.CreatedAt})
	}
	return items, nil
}
