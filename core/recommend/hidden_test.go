package recommend

import (
	"testing"
	"time"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
)

// TestHiddenSongsAndArtistsAreLeftOutOfEveryRecommendationSource checks
// autoplay, magic shuffle and Discover, which share the hidden choice with the feed.
func TestHiddenSongsAndArtistsAreLeftOutOfEveryRecommendationSource(t *testing.T) {
	environment := newTestEnvironment(t)
	seedListening(t, environment)
	ctx := t.Context()
	if err := environment.library.BlockRecommendation(ctx, library.BlockTrack, "radio1", "Title radio1"); err != nil {
		t.Fatal(err)
	}
	if err := environment.library.BlockRecommendation(ctx, library.BlockArtist, "artist:r2", "Name artist:r2"); err != nil {
		t.Fatal(err)
	}
	seed := makeTrack("seed", "artist:seed", "")

	extension, err := environment.engine.Extend(ctx, nil, []music.Track{seed})
	if err != nil {
		t.Fatal(err)
	}
	mixed, err := environment.engine.Mix(ctx, []music.Track{seed}, nil, 20)
	if err != nil {
		t.Fatal(err)
	}
	discovered := environment.discover(t)

	for _, track := range extension {
		assertNotHidden(t, "Extend", track)
	}
	for _, track := range mixed {
		assertNotHidden(t, "Mix", track)
	}
	for _, item := range discovered {
		assertNotHidden(t, "Discover", item.Track)
	}
}

func assertNotHidden(t *testing.T, source string, track music.Track) {
	t.Helper()
	if track.VideoID == "radio1" || track.VideoID == "radio2" {
		t.Errorf("%s offered the hidden track %s", source, track.VideoID)
	}
}

// TestHidingKeepsTheTasteSignalsOfASong checks that hiding is a filter only:
// the artist keeps its affinity, so other songs of it stay ranked as before.
func TestHidingKeepsTheTasteSignalsOfASong(t *testing.T) {
	environment := newTestEnvironment(t)
	favorite := makeTrack("fav", "artist:fav", "")
	environment.like(t, favorite, time.Hour)
	if err := environment.library.BlockRecommendation(t.Context(), library.BlockTrack, "fav", "fav"); err != nil {
		t.Fatal(err)
	}

	profile, err := environment.engine.Profile(t.Context())
	if err != nil {
		t.Fatal(err)
	}
	if !profile.excludes(favorite) {
		t.Error("the hidden song is not excluded")
	}
	if profile.Artists["artist:fav"] <= 0 {
		t.Errorf("the artist lost its affinity: %v", profile.Artists["artist:fav"])
	}
}
