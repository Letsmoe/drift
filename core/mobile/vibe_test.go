package mobile

import (
	"context"
	"fmt"
	"slices"
	"testing"

	"github.com/letsmoe/drift/core/music"
	"github.com/letsmoe/drift/core/queue"
	"github.com/letsmoe/drift/core/recommend"
)

// vibeCatalog answers every song search with 30 songs named after the query,
// so extensions have fresh songs to find.
type vibeCatalog struct{}

func (catalog vibeCatalog) Radio(context.Context, string) ([]music.Track, error) {
	return nil, nil
}

func (catalog vibeCatalog) SearchSongs(_ context.Context, query string) ([]music.Track, error) {
	tracks := []music.Track{}
	for index := range 30 {
		videoID := fmt.Sprintf("%s-%d", query, index)
		tracks = append(tracks, music.Track{
			VideoID: videoID, Title: "Rain " + videoID,
			Artists: []music.Artist{{ID: "artist-" + videoID, Name: "Artist"}}, Album: &music.Album{ID: "album-" + videoID, Name: "Album"},
		})
	}
	return tracks, nil
}

func (catalog vibeCatalog) Home(context.Context) (music.HomePage, error) {
	return music.HomePage{}, nil
}

func (catalog vibeCatalog) Artist(context.Context, string) (music.ArtistPage, error) {
	return music.ArtistPage{}, nil
}

func (catalog vibeCatalog) Album(context.Context, string) (music.AlbumPage, error) {
	return music.AlbumPage{}, nil
}

func openVibeCore(t *testing.T) *Core {
	t.Helper()
	core, _ := openTestCore(t)
	core.engine = recommend.New(core.library, vibeCatalog{})
	return core
}

func TestVibeInterpretNamesThePhraseAndPicksThemes(t *testing.T) {
	core := openVibeCore(t)

	encoded, err := core.VibeInterpret("rainy sunday")
	if err != nil {
		t.Fatal(err)
	}

	vibe := decodeInto[recommend.Vibe](t, encoded)
	if vibe.Name != "Rainy Sunday" || !slices.Contains(vibe.Themes, recommend.ThemeRain) {
		t.Errorf("vibe = %+v, want the name and the rain theme", vibe)
	}
}

func TestVibeMixReturnsTheVibeAndTheTracksWithoutTouchingTheQueue(t *testing.T) {
	core := openVibeCore(t)
	core.queue.Play([]music.Track{{VideoID: "before"}}, music.ItemKindSong, 0, "album:x")

	encoded, err := core.VibeMix("rainy sunday")
	if err != nil {
		t.Fatal(err)
	}

	mix := decodeInto[recommend.VibeMix](t, encoded)
	if mix.Vibe.Name != "Rainy Sunday" || len(mix.Tracks) != 40 {
		t.Errorf("mix = %q with %d tracks, want Rainy Sunday with 40", mix.Vibe.Name, len(mix.Tracks))
	}
	if core.queue.State().Context != "album:x" {
		t.Error("building a vibe mix must not change the queue")
	}
}

func TestVibeMixFailsForABlankPhrase(t *testing.T) {
	core := openVibeCore(t)

	_, err := core.VibeMix("  ")

	if err == nil {
		t.Fatal("a blank phrase must fail")
	}
}

func TestVibePlayStartsTheMixWithItsContext(t *testing.T) {
	core := openVibeCore(t)
	built, err := core.VibeMix("Rainy Sunday")
	if err != nil {
		t.Fatal(err)
	}
	mix := decodeInto[recommend.VibeMix](t, built)
	tracksJSON := mustEncode(mix.Tracks)

	encoded, err := core.VibePlay("Rainy Sunday", tracksJSON, 2)
	if err != nil {
		t.Fatal(err)
	}

	state := decodeInto[queue.State](t, encoded)
	if state.Context != "vibe:rainy sunday" || len(state.Entries) != 40 || state.Index != 2 {
		t.Errorf("state = context %q, %d entries, index %d, want vibe:rainy sunday, 40, 2", state.Context, len(state.Entries), state.Index)
	}
}

func TestAutoplayExtendsTheVibeMixWithNewSongs(t *testing.T) {
	core := openVibeCore(t)
	built, err := core.VibeMix("rainy sunday")
	if err != nil {
		t.Fatal(err)
	}
	mix := decodeInto[recommend.VibeMix](t, built)
	_, err = core.VibePlay("rainy sunday", mustEncode(mix.Tracks), 0)
	if err != nil {
		t.Fatal(err)
	}

	more, err := engineExtender{core: core}.Extend(t.Context(), nil, mix.Tracks)
	if err != nil {
		t.Fatal(err)
	}

	if len(more) == 0 {
		t.Fatal("autoplay found no more songs for the vibe")
	}
	for _, track := range more {
		if slices.ContainsFunc(mix.Tracks, func(old music.Track) bool { return old.VideoID == track.VideoID }) {
			t.Errorf("%s was queued already", track.VideoID)
		}
	}
}

func TestAutoplayIgnoresTheVibeMixOutsideItsContext(t *testing.T) {
	core := openVibeCore(t)
	built, err := core.VibeMix("rainy sunday")
	if err != nil {
		t.Fatal(err)
	}
	mix := decodeInto[recommend.VibeMix](t, built)
	_, err = core.VibePlay("rainy sunday", mustEncode(mix.Tracks), 0)
	if err != nil {
		t.Fatal(err)
	}
	core.queue.Play([]music.Track{{VideoID: "other"}}, music.ItemKindSong, 0, "album:x")

	more, err := core.extendVibe(t.Context(), nil, []music.Track{{VideoID: "other"}})
	if err != nil {
		t.Fatal(err)
	}

	if len(more) != 0 {
		t.Errorf("extended %d songs outside the vibe's context, want none", len(more))
	}
}
