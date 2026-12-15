package mobile

import (
	"fmt"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
)

// SetRecommendationFeedback gives a track (music.Track JSON) "more" or "less"
// feedback, or takes it back with "none". The track leaves the memoized feed at
// once when it is now hidden; its artist and album weigh in at the next re-rank.
func (core *Core) SetRecommendationFeedback(trackJSON, kind, feedback string) error {
	if core.engine == nil {
		return errRecommendUnavailable
	}
	verdict, err := parseFeedbackKind(feedback)
	if err != nil {
		return err
	}
	var track music.Track
	err = decode(trackJSON, &track)
	if err != nil {
		return err
	}
	return core.engine.Feedback(core.ctx, track, music.ItemKind(kind), verdict)
}

// RecommendationFeedback takes a JSON array of video IDs and returns
// {"videoId": library.TrackFeedback}; videos without feedback are absent.
func (core *Core) RecommendationFeedback(videoIDsJSON string) (string, error) {
	lib, err := core.requireLibrary()
	if err != nil {
		return "", err
	}
	var videoIDs []string
	err = decode(videoIDsJSON, &videoIDs)
	if err != nil {
		return "", err
	}
	feedback, err := lib.RecommendationFeedback(core.ctx, videoIDs)
	return encodeResult(feedback, err)
}

func parseFeedbackKind(feedback string) (library.FeedbackKind, error) {
	switch feedback {
	case "more":
		return library.FeedbackMore, nil
	case "less":
		return library.FeedbackLess, nil
	case "none", "":
		return library.FeedbackNone, nil
	}
	return library.FeedbackNone, fmt.Errorf("unknown feedback %q, want more, less or none", feedback)
}
