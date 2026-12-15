package recommend

import (
	"context"
	"database/sql"
	"fmt"
	"time"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
)

// feedbackQuery reads the verdicts since ?.
const feedbackQuery = `SELECT video_id, kind, count, updated_at FROM recommendation_feedback
	WHERE updated_at >= ? AND ` + songsOnly

// lessFeedbackQuery reads every "less like this" regardless of age, so a
// repeated verdict can hide a track for good.
const lessFeedbackQuery = `SELECT video_id, count, updated_at FROM recommendation_feedback
	WHERE kind = 'less' AND ` + songsOnly

// Feedback records "more of this" or "less like this" for a track, then drops
// the track from the memoized feed when it is now hidden, so a "less" takes
// effect at once without re-ranking anything else. FeedbackNone takes the
// verdict back. The effect on the artist and album shows at the next re-rank.
func (e *Engine) Feedback(ctx context.Context, track music.Track, kind music.ItemKind, feedback library.FeedbackKind) error {
	err := e.library.SetRecommendationFeedback(ctx, track, kind, feedback)
	if err != nil {
		return err
	}
	return e.ApplyExclusions(ctx)
}

// feedbackSignals turns the verdicts since the given time into signals.
func (e *Engine) feedbackSignals(ctx context.Context, since string) ([]signal, error) {
	signals := []signal{}
	err := e.queryRows(ctx, feedbackQuery, []any{since}, func(rows *sql.Rows) error {
		var videoID, kind, updatedAt string
		var count int
		err := rows.Scan(&videoID, &kind, &count, &updatedAt)
		if err != nil {
			return fmt.Errorf("scan feedback: %w", err)
		}
		at, err := library.ParseTime(updatedAt)
		if err != nil {
			return err
		}
		weight := feedbackWeight(library.FeedbackKind(kind), count)
		signals = append(signals, signal{videoID: videoID, weight: weight, at: at})
		return nil
	})
	return signals, err
}

// feedbackWeight is the signal of one verdict repeated count times in a row.
func feedbackWeight(kind library.FeedbackKind, count int) float64 {
	repeats := float64(min(count, feedbackCountCap))
	if kind == library.FeedbackLess {
		return weightLessLikeThis * repeats
	}
	return weightMoreLikeThis * repeats
}

// hiddenTracks reads the tracks "less like this" keeps out of the output.
func (e *Engine) hiddenTracks(ctx context.Context, now time.Time) (map[string]bool, error) {
	hidden := map[string]bool{}
	err := e.queryRows(ctx, lessFeedbackQuery, nil, func(rows *sql.Rows) error {
		var videoID, updatedAt string
		var count int
		err := rows.Scan(&videoID, &count, &updatedAt)
		if err != nil {
			return fmt.Errorf("scan less feedback: %w", err)
		}
		at, err := library.ParseTime(updatedAt)
		if err != nil {
			return err
		}
		if isHidden(count, now.Sub(at)) {
			hidden[videoID] = true
		}
		return nil
	})
	return hidden, err
}

// isHidden reports whether a "less like this" given count times in a row, the
// last one age ago, still keeps the track out: repeated verdicts for good, a
// single one for lessHideWindow.
func isHidden(count int, age time.Duration) bool {
	return count >= lessRepeatsToHide || age < lessHideWindow
}
