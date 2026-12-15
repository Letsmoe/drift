package mobile

import (
	"testing"

	"github.com/letsmoe/drift/core/library"
)

const feedbackTrackJSON = `{"videoId":"vid1","title":"One","artists":[{"name":"A","id":"a1"}]}`

func readFeedback(t *testing.T, core *Core) map[string]library.TrackFeedback {
	t.Helper()
	encoded, err := core.RecommendationFeedback(`["vid1"]`)
	if err != nil {
		t.Fatal(err)
	}
	return decodeInto[map[string]library.TrackFeedback](t, encoded)
}

func TestRecommendationFeedbackRoundTrip(t *testing.T) {
	core, _ := openTestCore(t)

	err := core.SetRecommendationFeedback(feedbackTrackJSON, "song", "less")
	if err != nil {
		t.Fatal(err)
	}
	err = core.SetRecommendationFeedback(feedbackTrackJSON, "song", "less")
	if err != nil {
		t.Fatal(err)
	}
	entry := readFeedback(t, core)["vid1"]
	if entry.Kind != library.FeedbackLess || entry.Count != 2 {
		t.Fatalf("feedback = %+v, want less x2", entry)
	}

	err = core.SetRecommendationFeedback(feedbackTrackJSON, "song", "none")
	if err != nil {
		t.Fatal(err)
	}
	if feedback := readFeedback(t, core); len(feedback) != 0 {
		t.Fatalf("feedback after none = %+v", feedback)
	}
}

func TestRecommendationFeedbackRejectsUnknownKinds(t *testing.T) {
	core, _ := openTestCore(t)

	err := core.SetRecommendationFeedback(feedbackTrackJSON, "song", "sideways")
	if err == nil {
		t.Fatal("accepted an unknown feedback kind")
	}
}
