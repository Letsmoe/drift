package mobile

import (
	"context"
	"slices"
	"strings"
	"testing"

	"github.com/letsmoe/drift/core/music"
	"github.com/letsmoe/drift/core/queue"
	"github.com/letsmoe/drift/core/recommend"
)

// eraCatalog serves one artist "s" with three albums in the 80s, one in the
// 90s and one in the 70s, eight songs on each.
type eraCatalog struct{}

func (catalog eraCatalog) Radio(context.Context, string) ([]music.Track, error) {
	return nil, nil
}

func (catalog eraCatalog) SearchSongs(context.Context, string) ([]music.Track, error) {
	return nil, nil
}

func (catalog eraCatalog) Home(context.Context) (music.HomePage, error) {
	return music.HomePage{}, nil
}

func (catalog eraCatalog) Artist(_ context.Context, browseID string) (music.ArtistPage, error) {
	albums := []music.Item{}
	for albumIdentifier, year := range map[string]string{"a81": "1981", "a84": "1984", "a88": "1988", "a94": "1994", "a75": "Single • 1975"} {
		albums = append(albums, music.Item{Kind: music.ItemKindAlbum, ID: albumIdentifier, Title: albumIdentifier, Subtitle: year})
	}
	slices.SortFunc(albums, func(left, right music.Item) int { return strings.Compare(left.ID, right.ID) })
	return music.ArtistPage{ID: browseID, Name: "Seed", Shelves: []music.Shelf{{Title: "Albums", Items: albums}}}, nil
}

func (catalog eraCatalog) Album(_ context.Context, browseID string) (music.AlbumPage, error) {
	tracks := []music.Track{}
	for _, suffix := range []string{"1", "2", "3", "4", "5", "6", "7", "8"} {
		tracks = append(tracks, music.Track{
			VideoID: browseID + "-" + suffix, Title: "Song " + suffix,
			Artists: []music.Artist{{ID: "s", Name: "Seed"}}, Album: &music.Album{ID: browseID, Name: browseID},
		})
	}
	return music.AlbumPage{ID: browseID, Title: browseID, Tracks: tracks}, nil
}

func openEraCore(t *testing.T) *Core {
	t.Helper()
	core, _ := openTestCore(t)
	core.engine = recommend.New(core.library, eraCatalog{})
	return core
}

func TestEraDecadesListsTheArtistsDecades(t *testing.T) {
	core := openEraCore(t)

	encoded, err := core.EraDecades("s")
	if err != nil {
		t.Fatal(err)
	}

	decades := decodeInto[[]int](t, encoded)
	if !slices.Equal(decades, []int{1970, 1980, 1990}) {
		t.Errorf("decades = %v, want [1970 1980 1990]", decades)
	}
}

func TestEraStartPlaysTheDecadeWithItsContext(t *testing.T) {
	core := openEraCore(t)

	encoded, err := core.EraStart("artist", "s", "Seed", 1980)
	if err != nil {
		t.Fatal(err)
	}

	state := decodeInto[queue.State](t, encoded)
	if state.Context != "era:1980:artist:s" {
		t.Errorf("context = %q, want era:1980:artist:s", state.Context)
	}
	if len(state.Entries) == 0 {
		t.Fatal("the era radio queued nothing")
	}
	for _, entry := range state.Entries {
		if !strings.HasPrefix(entry.Track.VideoID, "a81-") && !strings.HasPrefix(entry.Track.VideoID, "a84-") && !strings.HasPrefix(entry.Track.VideoID, "a88-") {
			t.Errorf("%s is not from an 80s album", entry.Track.VideoID)
		}
	}
}

func TestEraStartKeepsTheQueueWhenTheDecadeIsEmpty(t *testing.T) {
	core := openEraCore(t)
	core.queue.Play([]music.Track{{VideoID: "before"}}, music.ItemKindSong, 0, "album:x")

	_, err := core.EraStart("artist", "s", "Seed", 1960)

	if err == nil {
		t.Fatal("a decade without songs must fail")
	}
	if core.queue.State().Context != "album:x" {
		t.Error("the queue was replaced although the era radio found nothing")
	}
}

func TestAutoplayExtendsTheEraRadioWithNewSongsOfTheDecade(t *testing.T) {
	core := openEraCore(t)
	started, err := core.EraStart("artist", "s", "Seed", 1980)
	if err != nil {
		t.Fatal(err)
	}
	state := decodeInto[queue.State](t, started)
	queued := []music.Track{}
	for _, entry := range state.Entries {
		queued = append(queued, entry.Track)
	}

	more, err := engineExtender{core: core}.Extend(t.Context(), nil, queued)
	if err != nil {
		t.Fatal(err)
	}

	if len(more) == 0 {
		t.Fatal("autoplay found no more songs of the decade")
	}
	for _, track := range more {
		if slices.ContainsFunc(queued, func(old music.Track) bool { return old.VideoID == track.VideoID }) {
			t.Errorf("%s was queued already", track.VideoID)
		}
		if strings.HasPrefix(track.VideoID, "a94-") || strings.HasPrefix(track.VideoID, "a75-") {
			t.Errorf("%s is not from the 80s", track.VideoID)
		}
	}
}

func TestAutoplayIgnoresTheEraRadioOutsideItsContext(t *testing.T) {
	core := openEraCore(t)
	_, err := core.EraStart("artist", "s", "Seed", 1980)
	if err != nil {
		t.Fatal(err)
	}
	core.queue.Play([]music.Track{{VideoID: "other"}}, music.ItemKindSong, 0, "album:x")

	tracks, err := core.extendEra(t.Context(), nil, nil)

	if err != nil || len(tracks) != 0 {
		t.Errorf("extendEra = %v, %v, want nothing outside the era radio", tracks, err)
	}
}
