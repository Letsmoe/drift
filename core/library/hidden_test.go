package library

import (
	"testing"

	"github.com/letsmoe/drift/core/music"
)

func TestIsHiddenFollowsBlocksAndTheirChanges(t *testing.T) {
	library, _ := openTestLibrary(t)
	ctx := t.Context()
	song := smartTestTrack("s1", "Song", "UC1", "Artist", "A1", 100)
	featuring := music.Track{VideoID: "s2", Artists: []music.Artist{{ID: "UC9", Name: "Other"}, {ID: "UC1", Name: "Artist"}}}

	if library.IsHidden(song) {
		t.Fatal("a track is hidden before anything was")
	}
	if err := library.BlockRecommendation(ctx, BlockTrack, "s1", "Song"); err != nil {
		t.Fatal(err)
	}
	if !library.IsHidden(song) {
		t.Error("a hidden song is not hidden")
	}
	if err := library.BlockRecommendation(ctx, BlockArtist, "UC1", "Artist"); err != nil {
		t.Fatal(err)
	}
	if !library.IsHidden(featuring) {
		t.Error("a song featuring a hidden artist is not hidden")
	}
	if err := library.UnblockRecommendation(ctx, BlockTrack, "s1"); err != nil {
		t.Fatal(err)
	}
	if !library.IsHidden(song) {
		t.Error("the song is not hidden through its artist")
	}
	if err := library.UnblockRecommendation(ctx, BlockArtist, "UC1"); err != nil {
		t.Fatal(err)
	}
	if library.IsHidden(song) || library.IsHidden(featuring) {
		t.Error("unhiding did not reach the remembered set")
	}
}

func TestIsHiddenSeesBlocksRestoredFromSync(t *testing.T) {
	library, _ := openTestLibrary(t)
	song := testTrack("s1")
	if library.IsHidden(song) {
		t.Fatal("hidden before the sync")
	}

	block := RecommendationBlock{Kind: BlockTrack, ID: "s1", Name: "Song", CreatedAt: library.now()}
	if err := library.RestoreBlock(t.Context(), block); err != nil {
		t.Fatal(err)
	}
	if !library.IsHidden(song) {
		t.Error("a restored block is not hidden")
	}
}

func TestPodcastBlocksAreNotHiddenSongs(t *testing.T) {
	library, _ := openTestLibrary(t)
	if err := library.BlockRecommendation(t.Context(), BlockPodcast, "MPSP1", "Show"); err != nil {
		t.Fatal(err)
	}
	items, err := library.HiddenItems(t.Context())
	if err != nil {
		t.Fatal(err)
	}
	if len(items.Songs) != 0 || len(items.Artists) != 0 {
		t.Fatalf("hidden items = %+v, want none", items)
	}
}

func TestHiddenItemsListsSongsWithTheirMetadataAndArtists(t *testing.T) {
	library, clock := openTestLibrary(t)
	ctx := t.Context()
	known := smartTestTrack("s1", "Known", "UC1", "Artist", "A1", 100)
	if err := library.SaveTracks(ctx, []music.Track{known}, music.ItemKindSong); err != nil {
		t.Fatal(err)
	}
	if err := library.BlockRecommendation(ctx, BlockTrack, "s1", "Known"); err != nil {
		t.Fatal(err)
	}
	clock.advance(1000000000)
	if err := library.BlockRecommendation(ctx, BlockTrack, "s2", "Unknown"); err != nil {
		t.Fatal(err)
	}
	if err := library.BlockRecommendation(ctx, BlockArtist, "UC1", "Artist"); err != nil {
		t.Fatal(err)
	}

	items, err := library.HiddenItems(ctx)
	if err != nil {
		t.Fatal(err)
	}
	if len(items.Songs) != 2 || items.Songs[0].Track.VideoID != "s2" || items.Songs[0].Track.Title != "Unknown" {
		t.Fatalf("songs = %+v, want the newest first with the stored title as fallback", items.Songs)
	}
	if len(items.Songs[1].Track.Artists) != 1 || items.Songs[1].Track.Artists[0].Name != "Artist" {
		t.Errorf("a known song lost its artists: %+v", items.Songs[1].Track)
	}
	if len(items.Artists) != 1 || items.Artists[0].ID != "UC1" || items.Artists[0].Name != "Artist" {
		t.Errorf("artists = %+v", items.Artists)
	}
}

func TestSmartPlaylistsLeaveOutHiddenSongsAndArtists(t *testing.T) {
	library, _, _ := smartFixture(t)
	ctx := t.Context()
	everything := SmartRules{Limit: 100}
	assertSmartResult(t, library, everything, "a", "b", "c", "f", "g")

	if err := library.BlockRecommendation(ctx, BlockTrack, "f", "Foxtrot"); err != nil {
		t.Fatal(err)
	}
	assertSmartResult(t, library, everything, "a", "b", "c", "g")

	if err := library.BlockRecommendation(ctx, BlockArtist, "UC1", "Common"); err != nil {
		t.Fatal(err)
	}
	assertSmartResult(t, library, everything, "g")

	if err := library.UnblockRecommendation(ctx, BlockArtist, "UC1"); err != nil {
		t.Fatal(err)
	}
	assertSmartResult(t, library, everything, "a", "b", "c", "g")
}
