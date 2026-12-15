package recommend

import (
	"context"
	"testing"
	"time"

	"github.com/letsmoe/drift/core/music"
)

// discover returns the first page of a freshly built discovery queue.
func (environment *testEnvironment) discover(t *testing.T) []Item {
	t.Helper()
	items, err := environment.engine.Discover(context.Background(), 100, 0, true)
	if err != nil {
		t.Fatalf("discover: %v", err)
	}
	return items
}

// recordView stores one preview view and returns what it counted as.
func (environment *testEnvironment) recordView(t *testing.T, track music.Track, watchedSeconds float64) DiscoverOutcome {
	t.Helper()
	outcome, err := environment.engine.RecordDiscoverView(context.Background(), track, SourceRadio, watchedSeconds)
	if err != nil {
		t.Fatalf("record view of %s: %v", track.VideoID, err)
	}
	return outcome
}

func TestDiscoverLeavesOutPlayedLikedAndDislikedTracks(t *testing.T) {
	environment := newTestEnvironment(t)
	seedListening(t, environment)
	radio := environment.catalog.radios["seed"]
	environment.play(t, radio[1], 40*24*time.Hour)
	environment.like(t, radio[2], 40*24*time.Hour)
	disliked := makeTrack("radio3", "artist:r3", "album:r3")
	environment.catalog.radios["seed"] = append(radio, disliked)
	environment.dislike(t, disliked, time.Hour)

	feed := environment.feed(t)
	if itemByVideoID(feed, "radio1") == nil {
		t.Fatal("the plain feed lacks radio1, so the test proves nothing")
	}
	items := environment.discover(t)

	for _, videoID := range []string{"radio1", "radio2", "radio3", "seed"} {
		if itemByVideoID(items, videoID) != nil {
			t.Errorf("%s is in Discover, want it left out", videoID)
		}
	}
	if itemByVideoID(items, "top1") == nil || itemByVideoID(items, "home1") == nil {
		t.Errorf("unplayed tracks missing from Discover: %+v", items)
	}
}

func TestDiscoverDoesNotRepeatWhatItShowed(t *testing.T) {
	environment := newTestEnvironment(t)
	seedListening(t, environment)
	before := environment.discover(t)
	shown := itemByVideoID(before, "top1")
	if shown == nil {
		t.Fatal("top1 missing from the first Discover")
	}

	environment.recordView(t, shown.Track, 8)
	after := environment.discover(t)

	if itemByVideoID(after, "top1") != nil {
		t.Error("top1 came back right after it was shown")
	}
	if itemByVideoID(after, "top2") == nil {
		t.Error("top2 vanished although it was never shown")
	}
}

func TestDiscoverPagesAreStableWhileViewsComeIn(t *testing.T) {
	environment := newTestEnvironment(t)
	seedListening(t, environment)
	ctx := context.Background()
	first, err := environment.engine.Discover(ctx, 2, 0, true)
	if err != nil {
		t.Fatal(err)
	}
	environment.recordView(t, first[0].Track, 1)
	environment.recordView(t, first[1].Track, 20)
	second, err := environment.engine.Discover(ctx, 2, 2, false)
	if err != nil {
		t.Fatal(err)
	}

	for _, later := range second {
		for _, earlier := range first {
			if later.Track.VideoID == earlier.Track.VideoID {
				t.Errorf("%s is on both pages", later.Track.VideoID)
			}
		}
	}
}

func TestDiscoverOutcomeFollowsTheWatchTime(t *testing.T) {
	cases := []struct {
		watched float64
		want    DiscoverOutcome
	}{
		{0, DiscoverSkipped},
		{4.9, DiscoverSkipped},
		{5, DiscoverSeen},
		{14.9, DiscoverSeen},
		{15, DiscoverListened},
		{30, DiscoverListened},
	}
	for _, testCase := range cases {
		if got := DiscoverOutcomeOf(testCase.watched); got != testCase.want {
			t.Errorf("watched %v s: outcome %d, want %d", testCase.watched, got, testCase.want)
		}
	}
}

func TestQuickSwipeCountsAsAnIgnoredImpression(t *testing.T) {
	environment := newTestEnvironment(t)
	track := makeTrack("quick", "artist:q", "album:q")

	outcome := environment.recordView(t, track, 2)

	profile, ignored, err := environment.engine.profileAt(context.Background(), testNow)
	if err != nil {
		t.Fatal(err)
	}
	if outcome != DiscoverSkipped || ignored["quick"].count != 1 {
		t.Fatalf("outcome %d with %d ignored impressions, want a skip and 1", outcome, ignored["quick"].count)
	}
	assertClose(t, "artist affinity sign", signOf(profile.Artists["artist:q"]), -1)
}

func TestLongListenCountsAsAClickedImpression(t *testing.T) {
	environment := newTestEnvironment(t)
	track := makeTrack("long", "artist:l", "album:l")

	outcome := environment.recordView(t, track, 20)

	profile, ignored, err := environment.engine.profileAt(context.Background(), testNow)
	if err != nil {
		t.Fatal(err)
	}
	if outcome != DiscoverListened || ignored["long"].count != 0 {
		t.Fatalf("outcome %d with %d ignored impressions, want a long listen and none", outcome, ignored["long"].count)
	}
	assertClose(t, "artist affinity sign", signOf(profile.Artists["artist:l"]), 1)
}

func TestMiddlingPreviewOnlyMarksTheTrackAsSeen(t *testing.T) {
	environment := newTestEnvironment(t)
	track := makeTrack("middle", "artist:m", "album:m")

	outcome := environment.recordView(t, track, 9)

	profile, ignored, err := environment.engine.profileAt(context.Background(), testNow)
	if err != nil {
		t.Fatal(err)
	}
	if outcome != DiscoverSeen || ignored["middle"].count != 0 {
		t.Fatalf("outcome %d with %d ignored impressions, want seen and none", outcome, ignored["middle"].count)
	}
	if _, known := profile.Artists["artist:m"]; known {
		t.Error("a middling preview moved the artist's affinity")
	}
}

func TestPreviewsLeaveNoPlayHistory(t *testing.T) {
	environment := newTestEnvironment(t)
	track := makeTrack("quiet", "artist:q", "album:q")
	environment.recordView(t, track, 25)

	recent, err := environment.library.RecentTracks(context.Background(), 10)
	if err != nil {
		t.Fatal(err)
	}
	if len(recent) != 0 {
		t.Errorf("recent tracks = %+v, want none", recent)
	}
}

func TestDiscoverFollowsTheSteering(t *testing.T) {
	environment := newTestEnvironment(t)
	seedListening(t, environment)
	before := environment.discover(t)
	err := environment.engine.SetSteering(context.Background(), Steering{Novelty: 1})
	if err != nil {
		t.Fatal(err)
	}

	after := environment.discover(t)

	if len(before) == 0 || len(after) == 0 {
		t.Fatalf("queues are empty: %d and %d", len(before), len(after))
	}
	known := itemByVideoID(after, "top1")
	unknown := itemByVideoID(after, "new1")
	if known == nil || unknown == nil || unknown.Score <= known.Score {
		t.Errorf("with novelty 1 the unknown artist's track must outscore the known one: %+v vs %+v", unknown, known)
	}
}

// signOf reduces an affinity to its sign.
func signOf(value float64) float64 {
	switch {
	case value > 0:
		return 1
	case value < 0:
		return -1
	}
	return 0
}
