package library

import (
	"context"
	"database/sql"
	"errors"
	"fmt"
	"time"

	"github.com/letsmoe/drift/core/music"
)

// FeedbackKind is the user's direct feedback on a recommended track.
type FeedbackKind string

// Feedback kinds. The values are what the recommendation_feedback table
// stores; FeedbackNone clears the feedback and is never stored.
const (
	FeedbackNone FeedbackKind = ""
	FeedbackMore FeedbackKind = "more"
	FeedbackLess FeedbackKind = "less"
)

// Valid reports whether kind is one the library stores or clears.
func (kind FeedbackKind) Valid() bool {
	return kind == FeedbackNone || kind == FeedbackMore || kind == FeedbackLess
}

// TrackFeedback is the latest feedback on one track.
type TrackFeedback struct {
	Kind FeedbackKind `json:"kind"`
	// Count is how many times in a row the same kind was given.
	Count     int       `json:"count"`
	UpdatedAt time.Time `json:"updatedAt"`
}

// SetRecommendationFeedback records "more of this" or "less like this" for a
// track and caches its metadata, so the engine can link the verdict to the
// track's artist and album. Giving the same kind again raises its count; the
// opposite kind replaces it; FeedbackNone removes it.
func (library *Library) SetRecommendationFeedback(ctx context.Context, track music.Track, kind music.ItemKind, feedback FeedbackKind) error {
	if !feedback.Valid() {
		return fmt.Errorf("library: unknown feedback %q", feedback)
	}
	if track.VideoID == "" {
		return errors.New("library: feedback on a track without a video ID")
	}
	err := library.inTransaction(ctx, func(tx *sql.Tx) error {
		err := library.upsertTrack(ctx, tx, track, kind)
		if err != nil {
			return err
		}
		if feedback == FeedbackNone {
			return deleteFeedback(ctx, tx, track.VideoID)
		}
		return library.storeFeedback(ctx, tx, track.VideoID, feedback)
	})
	return library.notifyChange(ctx, err, Change{Kind: ChangeFeedback, ID: track.VideoID})
}

func deleteFeedback(ctx context.Context, tx *sql.Tx, videoID string) error {
	_, err := tx.ExecContext(ctx, `DELETE FROM recommendation_feedback WHERE video_id = ?`, videoID)
	if err != nil {
		return fmt.Errorf("delete feedback of %s: %w", videoID, err)
	}
	return nil
}

// storeFeedback inserts the verdict, or raises the count when the stored kind
// is the same one.
func (library *Library) storeFeedback(ctx context.Context, tx *sql.Tx, videoID string, feedback FeedbackKind) error {
	_, err := tx.ExecContext(ctx, `INSERT INTO recommendation_feedback (video_id, kind, count, updated_at)
		VALUES (?, ?, 1, ?)
		ON CONFLICT (video_id) DO UPDATE SET
			count = CASE WHEN kind = excluded.kind THEN count + 1 ELSE 1 END,
			kind = excluded.kind,
			updated_at = excluded.updated_at`,
		videoID, string(feedback), library.timestamp())
	if err != nil {
		return fmt.Errorf("store feedback of %s: %w", videoID, err)
	}
	return nil
}

// RecommendationFeedback returns the feedback on the given videos; videos
// without feedback are absent.
func (library *Library) RecommendationFeedback(ctx context.Context, videoIDs []string) (map[string]TrackFeedback, error) {
	feedback := map[string]TrackFeedback{}
	if len(videoIDs) == 0 {
		return feedback, nil
	}
	rows, err := library.db.QueryContext(ctx,
		`SELECT video_id, kind, count, updated_at FROM recommendation_feedback WHERE video_id IN (`+placeholders(len(videoIDs))+`)`,
		stringArguments(videoIDs)...)
	if err != nil {
		return nil, fmt.Errorf("library: query feedback: %w", err)
	}
	defer func() { _ = rows.Close() }()
	for rows.Next() {
		var videoID, kind, updatedAt string
		var entry TrackFeedback
		err = rows.Scan(&videoID, &kind, &entry.Count, &updatedAt)
		if err != nil {
			return nil, fmt.Errorf("library: scan feedback: %w", err)
		}
		entry.Kind = FeedbackKind(kind)
		entry.UpdatedAt, err = ParseTime(updatedAt)
		if err != nil {
			return nil, fmt.Errorf("library: feedback time: %w", err)
		}
		feedback[videoID] = entry
	}
	err = rows.Err()
	if err != nil {
		return nil, fmt.Errorf("library: read feedback: %w", err)
	}
	return feedback, nil
}
