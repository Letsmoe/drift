package recommend

import (
	"context"
	"fmt"
	"testing"
	"time"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
)

// albumTracks builds count tracks "<albumID>-1" ... by artist:seed on the album.
func albumTracks(albumIdentifier string, count int) []music.Track {
	tracks := []music.Track{}
	for number := 1; number <= count; number++ {
		tracks = append(tracks, makeTrack(fmt.Sprintf("%s-%d", albumIdentifier, number), "artist:seed", albumIdentifier))
	}
	return tracks
}

// albumShelf lists albums as an artist page shelf.
func albumShelf(albumIDs ...string) music.Shelf {
	shelf := music.Shelf{Title: "Albums"}
	for _, albumIdentifier := range albumIDs {
		shelf.Items = append(shelf.Items, music.Item{Kind: music.ItemKindAlbum, ID: albumIdentifier, Title: albumIdentifier})
	}
	return shelf
}

// seedDeepCuts makes the user a fan of artist:seed with two albums: "album:a1"
// has one played track and "album:a2" none.
func seedDeepCuts(t *testing.T, environment *testEnvironment) {
	t.Helper()
	played := makeTrack("album:a1-1", "artist:seed", "album:a1")
	environment.like(t, played, time.Hour)
	environment.play(t, played, 3*24*time.Hour)
	hit := makeTrack("hit", "artist:seed", "album:a1")
	environment.catalog.artists["artist:seed"] = music.ArtistPage{
		ID: "artist:seed", Name: "Seed Artist",
		TopSongs: []music.Track{hit},
		Shelves:  []music.Shelf{albumShelf("album:a1", "album:a2")},
	}
	first := albumTracks("album:a1", 4)
	first[1] = hit
	environment.catalog.albums["album:a1"] = music.AlbumPage{ID: "album:a1", Title: "First", Tracks: first}
	environment.catalog.albums["album:a2"] = music.AlbumPage{ID: "album:a2", Title: "Second", Tracks: albumTracks("album:a2", 6)}
}

// TestFeedProposesUnplayedAlbumTracksAsDeepCuts checks the source, its reason
// and what it leaves out: played tracks and the artist's biggest hits.
func TestFeedProposesUnplayedAlbumTracksAsDeepCuts(t *testing.T) {
	environment := newTestEnvironment(t)
	seedDeepCuts(t, environment)
	// The same song as another video of the artist's top songs: found by title.
	rerelease := makeTrack("hit-video", "artist:seed", "album:a2")
	rerelease.Title = "TITLE HIT"
	environment.catalog.albums["album:a2"] = music.AlbumPage{ID: "album:a2", Tracks: append(albumTracks("album:a2", 2), rerelease)}
	environment.catalog.artists["artist:seed"] = music.ArtistPage{
		ID: "artist:seed", Name: "Seed Artist",
		TopSongs: []music.Track{{VideoID: "hit", Title: "Title Hit"}},
		Shelves:  []music.Shelf{albumShelf("album:a1", "album:a2")},
	}

	items := environment.feed(t)
	for _, videoID := range []string{"album:a1-3", "album:a1-4", "album:a2-1", "album:a2-2"} {
		item := itemByVideoID(items, videoID)
		if item == nil {
			t.Errorf("%s missing from the feed", videoID)
			continue
		}
		if item.Source != SourceDeepCuts || item.Reason.Text != "Deep cuts from Seed Artist" {
			t.Errorf("%s: source %q reason %q", videoID, item.Source, item.Reason.Text)
		}
	}
	for _, videoID := range []string{"album:a1-1", "hit", "hit-video"} {
		item := itemByVideoID(items, videoID)
		if item != nil && item.Source == SourceDeepCuts {
			t.Errorf("%s must not be a deep cut", videoID)
		}
	}
}

// TestDeepCutsRespectDislikesHiddenAndBlocks checks excluded tracks and
// blocked artists stay out, and that a blocked artist's albums are not fetched.
func TestDeepCutsRespectDislikesHiddenAndBlocks(t *testing.T) {
	environment := newTestEnvironment(t)
	seedDeepCuts(t, environment)
	ctx := context.Background()
	environment.dislike(t, makeTrack("album:a2-1", "artist:seed", "album:a2"), time.Hour)
	err := environment.library.BlockRecommendation(ctx, library.BlockTrack, "album:a2-2", "Blocked")
	if err != nil {
		t.Fatal(err)
	}

	items := environment.feed(t)
	for _, videoID := range []string{"album:a2-1", "album:a2-2"} {
		if itemByVideoID(items, videoID) != nil {
			t.Errorf("%s must be excluded", videoID)
		}
	}
	if itemByVideoID(items, "album:a2-3") == nil {
		t.Error("the other tracks of the album must stay")
	}

	err = environment.library.BlockRecommendation(ctx, library.BlockArtist, "artist:seed", "Seed Artist")
	if err != nil {
		t.Fatal(err)
	}
	albumCalls := environment.catalog.callCount("album")
	environment.feed(t)
	if environment.catalog.callCount("album") != albumCalls {
		t.Error("albums of a blocked artist must not be fetched")
	}
}

// TestDeepCutsNeedAStrongArtist checks that an artist below the affinity
// threshold has no albums mined.
func TestDeepCutsNeedAStrongArtist(t *testing.T) {
	environment := newTestEnvironment(t)
	seedDeepCuts(t, environment)
	strong := makeTrack("strong", "artist:strong", "album:s")
	for range 20 {
		environment.play(t, strong, time.Hour)
	}
	environment.catalog.artists["artist:strong"] = music.ArtistPage{ID: "artist:strong", Name: "Strong"}

	profile, err := environment.engine.Profile(context.Background())
	if err != nil {
		t.Fatal(err)
	}
	if profile.Artists["artist:seed"] >= deepCutMinimumAffinity {
		t.Fatalf("seed artist affinity %v must be below the threshold for this test", profile.Artists["artist:seed"])
	}
	items := environment.feed(t)
	if itemByVideoID(items, "album:a2-1") != nil {
		t.Error("a weak artist must not be mined for deep cuts")
	}
}

// TestLeastPlayedAlbumsComeFirst checks the album order and the per artist cap.
func TestLeastPlayedAlbumsComeFirst(t *testing.T) {
	page := music.ArtistPage{Shelves: []music.Shelf{
		albumShelf("a", "b", "c"),
		{Title: "Fans might also like", Items: []music.Item{{Kind: music.ItemKindArtist, ID: "x"}}},
		albumShelf("c", "d"),
	}}
	history := playHistory{albumTracks: map[string]int{"a": 5, "b": 0, "c": 2, "d": 0}}

	chosen := leastPlayedAlbums(0, page, history)
	if len(chosen) != deepCutAlbumsPerArtist {
		t.Fatalf("chosen %d albums, want %d", len(chosen), deepCutAlbumsPerArtist)
	}
	if chosen[0].album.ID != "b" || chosen[1].album.ID != "d" {
		t.Errorf("chosen %s and %s, want b and d", chosen[0].album.ID, chosen[1].album.ID)
	}
}

// TestDealAlbumsBoundsFetchesAndFavoursStrongArtists checks the fetch budget.
func TestDealAlbumsBoundsFetchesAndFavoursStrongArtists(t *testing.T) {
	albumsPerArtist := [][]deepCutAlbum{}
	for artistIndex := range deepCutArtistLimit {
		albums := []deepCutAlbum{}
		for number := range deepCutAlbumsPerArtist {
			albums = append(albums, deepCutAlbum{artistIndex: artistIndex, album: music.Item{ID: fmt.Sprintf("%d-%d", artistIndex, number)}})
		}
		albumsPerArtist = append(albumsPerArtist, albums)
	}

	dealt := dealAlbums(albumsPerArtist)
	if len(dealt) != deepCutAlbumFetchLimit {
		t.Fatalf("dealt %d albums, want %d", len(dealt), deepCutAlbumFetchLimit)
	}
	for artistIndex := range deepCutArtistLimit {
		if dealt[artistIndex].artistIndex != artistIndex {
			t.Errorf("round one album %d belongs to artist %d", artistIndex, dealt[artistIndex].artistIndex)
		}
	}
}

// TestDeepCutAlbumsAreCached checks a second ranking reads albums from the cache.
func TestDeepCutAlbumsAreCached(t *testing.T) {
	environment := newTestEnvironment(t)
	seedDeepCuts(t, environment)
	environment.feed(t)
	firstCalls := environment.catalog.callCount("album")
	if firstCalls == 0 || firstCalls > deepCutAlbumFetchLimit {
		t.Fatalf("album calls = %d, want 1 to %d", firstCalls, deepCutAlbumFetchLimit)
	}
	environment.feed(t)
	if environment.catalog.callCount("album") != firstCalls {
		t.Error("the second ranking must read the album pages from the cache")
	}
}

// TestDeepCutRowsAreCappedAndTitled checks the row title and the row cap.
func TestDeepCutRowsAreCappedAndTitled(t *testing.T) {
	scored := []Item{}
	for index, score := range []float64{1, 5, 3} {
		artistID := fmt.Sprintf("artist:%d", index)
		reason := deepCutsReason(artistID, fmt.Sprintf("Artist %d", index))
		scored = append(scored, makeRowItems(fmt.Sprintf("d%d-", index), reason, score, 3)...)
	}

	rows := groupRows(scored, nil, 10, 10)
	if len(rows) != maxDeepCutRows {
		t.Fatalf("rows = %d, want %d", len(rows), maxDeepCutRows)
	}
	if rows[0].Title != "Deep cuts from Artist 1" || rows[1].Title != "Deep cuts from Artist 2" {
		t.Errorf("rows are %q and %q", rows[0].Title, rows[1].Title)
	}
}

// TestNoveltySteeringBoostsDeepCuts checks the prior only rises on the novelty side.
func TestNoveltySteeringBoostsDeepCuts(t *testing.T) {
	newest := Steering{Novelty: 1}
	familiarest := Steering{Novelty: -1}
	novel := newest.sourcePriorFactor(SourceDeepCuts)
	assertClose(t, "neutral", Steering{}.sourcePriorFactor(SourceDeepCuts), 1)
	assertClose(t, "familiar", familiarest.sourcePriorFactor(SourceDeepCuts), 1)
	if novel <= 1 || novel >= newest.sourcePriorFactor(SourceExplore) {
		t.Errorf("novel factor = %v, want a modest boost above 1", novel)
	}
}
