package mobile

import (
	"strings"
	"testing"

	"github.com/letsmoe/drift/core/download"
	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
)

const likedRulesJSON = `{"conditions":[{"kind":"liked"}],"sort":"title"}`

func likeForSmartTest(t *testing.T, core *Core, videoID string) {
	t.Helper()
	track := music.Track{VideoID: videoID, Title: "Song " + videoID}
	err := core.library.SetRating(t.Context(), track, music.ItemKindSong, library.RatingLike)
	if err != nil {
		t.Fatal(err)
	}
}

func createLikedSmartPlaylist(t *testing.T, core *Core) library.SmartPlaylist {
	t.Helper()
	encoded, err := core.CreateSmartPlaylist("Liked", likedRulesJSON)
	if err != nil {
		t.Fatal(err)
	}
	return decodeInto[library.SmartPlaylist](t, encoded)
}

func TestSmartPlaylistsAreEmptyArraysUntilCreated(t *testing.T) {
	core, _ := openTestCore(t)

	encoded, err := core.SmartPlaylists()

	if err != nil || encoded != "[]" {
		t.Errorf("smart playlists = %q (err %v), want []", encoded, err)
	}
}

func TestSmartPlaylistCreateListUpdateDelete(t *testing.T) {
	core, _ := openTestCore(t)
	likeForSmartTest(t, core, "vid1")
	likeForSmartTest(t, core, "vid2")
	created := createLikedSmartPlaylist(t, core)
	if created.Rules.Match != library.SmartMatchAll || created.Rules.Limit != library.DefaultSmartLimit {
		t.Fatalf("created rules = %+v, want defaults filled in", created.Rules)
	}

	encoded, err := core.SmartPlaylists()
	if err != nil {
		t.Fatal(err)
	}
	summaries := decodeInto[[]library.SmartPlaylistSummary](t, encoded)
	if len(summaries) != 1 || !summaries[0].Smart || summaries[0].TrackCount != 2 || summaries[0].Thumbnails == nil {
		t.Fatalf("summaries = %+v, want one smart playlist of 2 tracks", summaries)
	}

	err = core.UpdateSmartPlaylist(created.ID, "Fewer", `{"conditions":[{"kind":"liked"}],"limit":1}`)
	if err != nil {
		t.Fatal(err)
	}
	encoded, err = core.SmartPlaylist(created.ID)
	if err != nil {
		t.Fatal(err)
	}
	page := decodeInto[library.SmartPlaylistPage](t, encoded)
	if page.Name != "Fewer" || len(page.Tracks) != 1 {
		t.Errorf("page = %+v, want Fewer with one track", page)
	}

	err = core.DeleteSmartPlaylist(created.ID)
	if err != nil {
		t.Fatal(err)
	}
	_, err = core.SmartPlaylist(created.ID)
	if err == nil {
		t.Error("deleted smart playlist can still be loaded")
	}
}

func TestEvaluateAndCountSmartRules(t *testing.T) {
	core, _ := openTestCore(t)
	likeForSmartTest(t, core, "vid1")
	likeForSmartTest(t, core, "vid2")

	count, err := core.CountSmartRules(likedRulesJSON)
	if err != nil || count != 2 {
		t.Errorf("count = %d (err %v), want 2", count, err)
	}
	encoded, err := core.EvaluateSmartRules(`{"conditions":[{"kind":"artistIs","target":{"name":"Nobody"}}]}`)
	if err != nil || encoded != "[]" {
		t.Errorf("evaluation = %q (err %v), want []", encoded, err)
	}
	_, err = core.CountSmartRules(`{"conditions":[{"kind":"notPlayedForDays"}]}`)
	if err == nil {
		t.Error("rules without days were accepted")
	}
}

func TestSmartPlaylistPresets(t *testing.T) {
	core, _ := openTestCore(t)

	presets := decodeInto[[]library.SmartPreset](t, core.SmartPlaylistPresets())
	if len(presets) != 4 || presets[0].Name != "Forgotten favourites" {
		t.Fatalf("presets = %+v, want 4 starting with Forgotten favourites", presets)
	}
	encoded, err := core.AddSmartPlaylistPreset(presets[1].ID)
	if err != nil {
		t.Fatal(err)
	}
	added := decodeInto[library.SmartPlaylist](t, encoded)
	if added.Name != "On repeat" {
		t.Errorf("added %q, want On repeat", added.Name)
	}
	_, err = core.AddSmartPlaylistPreset("nonsense")
	if err == nil || !strings.Contains(err.Error(), "nonsense") {
		t.Errorf("unknown preset error = %v", err)
	}
}

func TestSmartPlaylistDownloadsAsAKeptCollection(t *testing.T) {
	core, _ := openTestCore(t)
	core.SetAllowDownloads(false)
	likeForSmartTest(t, core, "vid1")
	created := createLikedSmartPlaylist(t, core)

	err := core.DownloadCollection(string(download.CollectionSmartPlaylist), created.ID, true)
	if err != nil {
		t.Fatal(err)
	}

	encoded, err := core.DownloadedCollection(string(download.CollectionSmartPlaylist), created.ID)
	if err != nil {
		t.Fatal(err)
	}
	collection := decodeInto[download.Collection](t, encoded)
	if !collection.Keep || collection.TrackCount != 1 || collection.Title != "Liked" {
		t.Errorf("collection = %+v, want a kept one titled Liked with one track", collection)
	}
}
