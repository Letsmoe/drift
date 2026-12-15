package recommend

import (
	"context"
	"testing"
	"time"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
)

// giveFeedback stores a verdict through the engine, age ago.
func (environment *testEnvironment) giveFeedback(t *testing.T, track music.Track, feedback library.FeedbackKind, age time.Duration) {
	t.Helper()
	environment.ago(age, func() {
		err := environment.engine.Feedback(context.Background(), track, music.ItemKindSong, feedback)
		if err != nil {
			t.Fatalf("feedback on %s: %v", track.VideoID, err)
		}
	})
}

// TestFeedbackWeightScalesWithRepeatsUpToTheCap checks the verdict signal.
func TestFeedbackWeightScalesWithRepeatsUpToTheCap(t *testing.T) {
	cases := []struct {
		kind   library.FeedbackKind
		count  int
		weight float64
	}{
		{library.FeedbackMore, 1, weightMoreLikeThis},
		{library.FeedbackMore, 2, 2 * weightMoreLikeThis},
		{library.FeedbackLess, 1, weightLessLikeThis},
		{library.FeedbackLess, 10, feedbackCountCap * weightLessLikeThis},
	}
	for _, testCase := range cases {
		got := feedbackWeight(testCase.kind, testCase.count)
		assertClose(t, string(testCase.kind), got, testCase.weight)
	}
}

// TestLessLikeThisIsStrongerThanAnIgnoredImpressionButNotADislike pins the ordering of the weights.
func TestLessLikeThisIsStrongerThanAnIgnoredImpressionButNotADislike(t *testing.T) {
	if !(weightDislike < weightLessLikeThis && weightLessLikeThis < weightIgnoredImpression*ignoredImpressionCap) {
		t.Errorf("less %v must sit between a dislike %v and the capped ignored impressions %v",
			weightLessLikeThis, weightDislike, weightIgnoredImpression*ignoredImpressionCap)
	}
}

// TestLessLikeThisPushesTheArtistAndAlbumDown checks the profile effect.
func TestLessLikeThisPushesTheArtistAndAlbumDown(t *testing.T) {
	environment := newTestEnvironment(t)
	environment.like(t, makeTrack("liked", "artist:other", "album:other"), time.Hour)
	environment.giveFeedback(t, makeTrack("annoying", "artist:annoying", "album:annoying"), library.FeedbackLess, time.Hour)

	profile := profileOf(t, environment)
	if profile.Artists["artist:annoying"] >= 0 {
		t.Errorf("artist affinity = %v, want negative", profile.Artists["artist:annoying"])
	}
	if profile.Albums["album:annoying"] >= 0 {
		t.Errorf("album affinity = %v, want negative", profile.Albums["album:annoying"])
	}
	if profile.Disliked["annoying"] {
		t.Error("less like this must not count as a dislike")
	}
}

// TestMoreOfThisRaisesTheArtistAndSeedsRadio checks the positive verdict.
func TestMoreOfThisRaisesTheArtistAndSeedsRadio(t *testing.T) {
	environment := newTestEnvironment(t)
	environment.giveFeedback(t, makeTrack("good", "artist:good", "album:good"), library.FeedbackMore, time.Hour)

	profile := profileOf(t, environment)
	if profile.Artists["artist:good"] <= 0 {
		t.Errorf("artist affinity = %v, want positive", profile.Artists["artist:good"])
	}
	if len(profile.Seeds) != 1 || profile.Seeds[0].VideoID != "good" {
		t.Errorf("seeds = %+v, want the track itself", profile.Seeds)
	}
}

// TestLessLikeThisHidesTheTrackForAMonthOnly checks the time window of one verdict.
func TestLessLikeThisHidesTheTrackForAMonthOnly(t *testing.T) {
	environment := newTestEnvironment(t)
	environment.giveFeedback(t, makeTrack("recent", "artist:a", "album:a"), library.FeedbackLess, 2*24*time.Hour)
	environment.giveFeedback(t, makeTrack("old", "artist:b", "album:b"), library.FeedbackLess, 40*24*time.Hour)

	profile := profileOf(t, environment)
	if !profile.excludes(makeTrack("recent", "artist:a", "album:a")) {
		t.Error("a track with a fresh less must be hidden")
	}
	if profile.excludes(makeTrack("old", "artist:b", "album:b")) {
		t.Error("a single less from long ago must not hide the track forever")
	}
}

// TestRepeatedLessLikeThisHidesForGood checks that repeats act like a dislike.
func TestRepeatedLessLikeThisHidesForGood(t *testing.T) {
	environment := newTestEnvironment(t)
	track := makeTrack("again", "artist:a", "album:a")
	environment.giveFeedback(t, track, library.FeedbackLess, 300*24*time.Hour)
	environment.giveFeedback(t, track, library.FeedbackLess, 299*24*time.Hour)

	if !profileOf(t, environment).excludes(track) {
		t.Error("two less in a row must hide the track however old")
	}
}

// TestMoreOfThisLiftsAnEarlierLess checks that the latest verdict wins.
func TestMoreOfThisLiftsAnEarlierLess(t *testing.T) {
	environment := newTestEnvironment(t)
	track := makeTrack("changed", "artist:a", "album:a")
	environment.giveFeedback(t, track, library.FeedbackLess, 2*time.Hour)
	environment.giveFeedback(t, track, library.FeedbackMore, time.Hour)

	if profileOf(t, environment).excludes(track) {
		t.Error("a later more must lift the hiding")
	}
}

// TestFeedbackDropsTheTrackFromTheMemoizedFeedWithoutAReRank checks the immediate effect.
func TestFeedbackDropsTheTrackFromTheMemoizedFeedWithoutAReRank(t *testing.T) {
	environment := newTestEnvironment(t)
	seedListening(t, environment)
	before := environment.feed(t)
	radioCalls := environment.catalog.callCount("radio")

	environment.giveFeedback(t, makeTrack("radio1", "artist:r1", "album:r1"), library.FeedbackLess, 0)

	after, err := environment.engine.Feed(context.Background(), 100, 0, false)
	if err != nil {
		t.Fatal(err)
	}
	if itemByVideoID(after, "radio1") != nil {
		t.Error("the track is still in the memoized feed")
	}
	if len(after) != len(before)-1 {
		t.Errorf("feed has %d items, want %d", len(after), len(before)-1)
	}
	if calls := environment.catalog.callCount("radio"); calls != radioCalls {
		t.Errorf("radio called %d times, want no re-rank (%d)", calls, radioCalls)
	}
}

// TestLessLikeThisSinksTheArtistAtTheNextReRank checks that other tracks of the artist rank lower.
func TestLessLikeThisSinksTheArtistAtTheNextReRank(t *testing.T) {
	environment := newTestEnvironment(t)
	seedListening(t, environment)
	environment.catalog.radios["seed"] = append(environment.catalog.radios["seed"], makeTrack("radio3", "artist:r1", "album:r3"))
	before := itemByVideoID(environment.feed(t), "radio3")

	environment.giveFeedback(t, makeTrack("radio1", "artist:r1", "album:r1"), library.FeedbackLess, 0)
	after := itemByVideoID(environment.feed(t), "radio3")

	if before == nil || after == nil || after.Score >= before.Score {
		t.Errorf("another track by the artist must rank lower: %+v then %+v", before, after)
	}
}
