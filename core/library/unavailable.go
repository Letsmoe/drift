package library

import (
	"context"
	"fmt"
	"sort"
	"time"
)

// unavailableTTL is how long a refusal is believed. Licensing changes, so a
// song is tried again after this, and a successful resolve clears it sooner.
const unavailableTTL = 7 * 24 * time.Hour

// RememberUnavailable records that videoID could not be played, with YouTube's
// own reason for diagnosis. A change is reported only when the video was not
// already known as unavailable.
func (library *Library) RememberUnavailable(ctx context.Context, videoID, reason string) error {
	if videoID == "" {
		return fmt.Errorf("library: remember unavailable: empty video id")
	}
	known, err := library.loadUnavailable()
	if err != nil {
		return err
	}
	wasUnavailable := library.isUnavailableIn(known, videoID)

	now := library.now()
	_, err = library.db.ExecContext(ctx, `INSERT INTO unavailable_video (video_id, reason, checked_at)
		VALUES (?, ?, ?)
		ON CONFLICT (video_id) DO UPDATE SET reason = excluded.reason, checked_at = excluded.checked_at`,
		videoID, reason, FormatTime(now))
	if err != nil {
		return fmt.Errorf("library: remember unavailable %s: %w", videoID, err)
	}
	library.setUnavailableChecked(videoID, now)
	if !wasUnavailable {
		library.emitChange(ctx, Change{Kind: ChangeUnavailable, ID: videoID})
	}
	return nil
}

// ForgetUnavailable clears a video after it resolved again. Forgetting one that
// is not remembered is not an error and reports nothing.
func (library *Library) ForgetUnavailable(ctx context.Context, videoID string) error {
	known, err := library.loadUnavailable()
	if err != nil {
		return err
	}
	_, remembered := known[videoID]
	if !remembered {
		return nil
	}
	wasUnavailable := library.isUnavailableIn(known, videoID)

	_, err = library.db.ExecContext(ctx, `DELETE FROM unavailable_video WHERE video_id = ?`, videoID)
	if err != nil {
		return fmt.Errorf("library: forget unavailable %s: %w", videoID, err)
	}
	library.dropUnavailableChecked(videoID)
	if wasUnavailable {
		library.emitChange(ctx, Change{Kind: ChangeUnavailable, ID: videoID})
	}
	return nil
}

// IsUnavailable reports whether videoID is remembered as unavailable and the
// refusal has not expired. It answers from memory so the queue can ask for
// every entry; a library that cannot be read reports nothing unavailable.
func (library *Library) IsUnavailable(videoID string) bool {
	known, err := library.loadUnavailable()
	if err != nil {
		return false
	}
	return library.isUnavailableIn(known, videoID)
}

// UnavailableVideoIDs lists the videos that are unavailable now, sorted.
func (library *Library) UnavailableVideoIDs() ([]string, error) {
	known, err := library.loadUnavailable()
	if err != nil {
		return nil, err
	}
	videoIDs := []string{}
	for videoID := range known {
		if library.isUnavailableIn(known, videoID) {
			videoIDs = append(videoIDs, videoID)
		}
	}
	sort.Strings(videoIDs)
	return videoIDs, nil
}

func (library *Library) isUnavailableIn(known map[string]time.Time, videoID string) bool {
	checkedAt, found := known[videoID]
	if !found {
		return false
	}
	return library.now().Before(checkedAt.Add(unavailableTTL))
}

// loadUnavailable returns the remembered refusals and the time each was
// checked, reading the table once. The map must not be modified.
func (library *Library) loadUnavailable() (map[string]time.Time, error) {
	library.unavailableMutex.Lock()
	defer library.unavailableMutex.Unlock()
	if library.unavailable != nil {
		return library.unavailable, nil
	}
	rows, err := library.db.QueryContext(context.Background(), `SELECT video_id, checked_at FROM unavailable_video`)
	if err != nil {
		return nil, fmt.Errorf("library: read unavailable videos: %w", err)
	}
	defer func() { _ = rows.Close() }()
	known := map[string]time.Time{}
	for rows.Next() {
		var videoID, checkedText string
		err = rows.Scan(&videoID, &checkedText)
		if err != nil {
			return nil, fmt.Errorf("library: scan unavailable video: %w", err)
		}
		checkedAt, err := ParseTime(checkedText)
		if err != nil {
			return nil, err
		}
		known[videoID] = checkedAt
	}
	if err = rows.Err(); err != nil {
		return nil, fmt.Errorf("library: read unavailable videos: %w", err)
	}
	library.unavailable = known
	return known, nil
}

// setUnavailableChecked and dropUnavailableChecked keep the remembered map in
// step with the table, replacing the map so readers never see a write.
func (library *Library) setUnavailableChecked(videoID string, checkedAt time.Time) {
	library.unavailableMutex.Lock()
	defer library.unavailableMutex.Unlock()
	updated := map[string]time.Time{videoID: checkedAt}
	for other, otherCheckedAt := range library.unavailable {
		if other != videoID {
			updated[other] = otherCheckedAt
		}
	}
	library.unavailable = updated
}

func (library *Library) dropUnavailableChecked(videoID string) {
	library.unavailableMutex.Lock()
	defer library.unavailableMutex.Unlock()
	updated := map[string]time.Time{}
	for other, checkedAt := range library.unavailable {
		if other != videoID {
			updated[other] = checkedAt
		}
	}
	library.unavailable = updated
}
