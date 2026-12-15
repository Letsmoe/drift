package library

import (
	"testing"
	"time"

	"github.com/letsmoe/drift/core/music"
)

func TestRecommendationFeedbackCountsRepeatsAndResetsOnTheOppositeKind(t *testing.T) {
	library, clock := openTestLibrary(t)
	ctx := t.Context()
	track := testTrack("video1")
	var changes []Change
	library.OnChange(func(change Change) { changes = append(changes, change) })

	set := func(kind FeedbackKind) {
		t.Helper()
		err := library.SetRecommendationFeedback(ctx, track, music.ItemKindSong, kind)
		if err != nil {
			t.Fatal(err)
		}
	}
	read := func() (TrackFeedback, bool) {
		t.Helper()
		feedback, err := library.RecommendationFeedback(ctx, []string{"video1"})
		if err != nil {
			t.Fatal(err)
		}
		entry, found := feedback["video1"]
		return entry, found
	}

	set(FeedbackLess)
	clock.advance(time.Hour)
	set(FeedbackLess)
	entry, found := read()
	if !found || entry.Kind != FeedbackLess || entry.Count != 2 {
		t.Fatalf("after two less = %+v (found %v), want less x2", entry, found)
	}

	set(FeedbackMore)
	entry, _ = read()
	if entry.Kind != FeedbackMore || entry.Count != 1 {
		t.Errorf("opposite kind = %+v, want more x1", entry)
	}

	set(FeedbackNone)
	if _, found = read(); found {
		t.Error("feedback survived being cleared")
	}
	if len(changes) != 4 || changes[0].Kind != ChangeFeedback || changes[0].ID != "video1" {
		t.Errorf("changes = %+v", changes)
	}
}

func TestRecommendationFeedbackRejectsUnknownKindsAndEmptyIDs(t *testing.T) {
	library, _ := openTestLibrary(t)
	ctx := t.Context()

	err := library.SetRecommendationFeedback(ctx, testTrack("video1"), music.ItemKindSong, FeedbackKind("sideways"))
	if err == nil {
		t.Error("stored an unknown feedback kind")
	}
	err = library.SetRecommendationFeedback(ctx, music.Track{}, music.ItemKindSong, FeedbackLess)
	if err == nil {
		t.Error("stored feedback on a track without an ID")
	}
}
