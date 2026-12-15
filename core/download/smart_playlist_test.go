package download

import (
	"slices"
	"testing"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
)

func likedSmartPlaylist(t *testing.T, fixture *fixture) library.SmartPlaylist {
	t.Helper()
	playlist, err := fixture.library.CreateSmartPlaylist(t.Context(), "Likes", library.SmartRules{
		Conditions: []library.SmartCondition{{Kind: library.SmartLiked}},
		Sort:       library.SmartSortTitle,
	})
	if err != nil {
		t.Fatal(err)
	}
	return playlist
}

func likeTrack(t *testing.T, fixture *fixture, videoID string) {
	t.Helper()
	err := fixture.library.SetRating(t.Context(), fixture.track(videoID), music.ItemKindSong, library.RatingLike)
	if err != nil {
		t.Fatal(err)
	}
}

func TestDownloadedSmartPlaylistFollowsItsContents(t *testing.T) {
	fixture := newFixture(t)
	manager := fixture.startManager()
	likeTrack(t, fixture, "aaa")
	likeTrack(t, fixture, "bbb")
	playlist := likedSmartPlaylist(t, fixture)
	ref := CollectionRef{Kind: CollectionSmartPlaylist, ID: playlist.ID}

	// The collection is kept even when the app asks for it not to be.
	err := manager.DownloadCollection(t.Context(), ref, false)
	if err != nil {
		t.Fatal(err)
	}
	waitForState(t, manager, "aaa", StateDone)
	waitForState(t, manager, "bbb", StateDone)
	collection, found, err := manager.Collection(t.Context(), ref)
	if err != nil || !found || !collection.Keep || collection.Title != "Likes" {
		t.Fatalf("collection = %+v, found %v, err %v, want a kept one titled Likes", collection, found, err)
	}

	likeTrack(t, fixture, "ccc")
	waitForState(t, manager, "ccc", StateDone)

	err = fixture.library.SetRating(t.Context(), fixture.track("aaa"), music.ItemKindSong, library.RatingNone)
	if err != nil {
		t.Fatal(err)
	}
	waitFor(t, "aaa to be removed", func() bool { return !fileExists(t, manager, "aaa") })
	if !fileExists(t, manager, "bbb") {
		t.Error("bbb was removed although its smart playlist still selects it")
	}
}

func TestEditingSmartPlaylistRulesChangesItsDownloads(t *testing.T) {
	fixture := newFixture(t)
	manager := fixture.startManager()
	likeTrack(t, fixture, "aaa")
	likeTrack(t, fixture, "bbb")
	playlist := likedSmartPlaylist(t, fixture)
	ref := CollectionRef{Kind: CollectionSmartPlaylist, ID: playlist.ID}
	err := manager.DownloadCollection(t.Context(), ref, true)
	if err != nil {
		t.Fatal(err)
	}
	waitForState(t, manager, "bbb", StateDone)

	err = fixture.library.UpdateSmartPlaylist(t.Context(), playlist.ID, "One", library.SmartRules{
		Conditions: []library.SmartCondition{{Kind: library.SmartLiked}},
		Sort:       library.SmartSortTitle,
		Limit:      1,
	})
	if err != nil {
		t.Fatal(err)
	}

	waitFor(t, "bbb to be removed", func() bool { return !fileExists(t, manager, "bbb") })
	videoIDs := downloadedVideoIDs(t, manager)
	if !slices.Equal(videoIDs, []string{"aaa"}) {
		t.Errorf("downloads = %v, want only aaa", videoIDs)
	}
}

func TestDeletingASmartPlaylistRemovesItsDownloads(t *testing.T) {
	fixture := newFixture(t)
	manager := fixture.startManager()
	likeTrack(t, fixture, "aaa")
	playlist := likedSmartPlaylist(t, fixture)
	ref := CollectionRef{Kind: CollectionSmartPlaylist, ID: playlist.ID}
	err := manager.DownloadCollection(t.Context(), ref, true)
	if err != nil {
		t.Fatal(err)
	}
	waitForState(t, manager, "aaa", StateDone)

	err = fixture.library.DeleteSmartPlaylist(t.Context(), playlist.ID)
	if err != nil {
		t.Fatal(err)
	}

	waitFor(t, "the collection to be removed", func() bool {
		_, found, err := manager.Collection(t.Context(), ref)
		return err == nil && !found
	})
	waitFor(t, "aaa to be removed", func() bool { return !fileExists(t, manager, "aaa") })
}

func downloadedVideoIDs(t *testing.T, manager *Manager) []string {
	t.Helper()
	items, err := manager.Downloaded(t.Context())
	if err != nil {
		t.Fatal(err)
	}
	videoIDs := []string{}
	for _, item := range items {
		videoIDs = append(videoIDs, item.Track.VideoID)
	}
	slices.Sort(videoIDs)
	return videoIDs
}
