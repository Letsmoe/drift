package library

import (
	"context"
	"database/sql"
	"encoding/json"
	"fmt"
	"time"

	"github.com/letsmoe/drift/core/music"
)

// Release kinds.
const (
	ReleaseAlbum  = "album"
	ReleaseSingle = "single"
)

// Release is an album or single of an artist the user follows or loves. New
// means new to Drift: FirstSeenAt is when an artist page first showed it.
type Release struct {
	// ID is the album's browse ID.
	ID         string `json:"id"`
	Kind       string `json:"kind"`
	Title      string `json:"title"`
	ArtistID   string `json:"artistId"`
	ArtistName string `json:"artistName"`
	// Year is the release year, 0 when the page gave none.
	Year        int               `json:"year"`
	Thumbnails  []music.Thumbnail `json:"thumbnails"`
	FirstSeenAt time.Time         `json:"firstSeenAt"`
	// Seen is true once the user opened or dismissed the release.
	Seen bool `json:"seen"`
}

// ReleaseFilter narrows Releases.
type ReleaseFilter struct {
	// Since leaves out releases first seen earlier; the zero time keeps all.
	Since time.Time
	// MinYear leaves out releases of earlier years; releases without a year stay.
	MinYear int
}

const releaseColumns = `id, kind, title, artist_id, artist_name, year, thumbnails, first_seen_at, seen_at`

// SaveReleases stores the releases not known yet, first seen now, and returns
// those. A known release keeps its first-seen time and seen state but takes the
// newer title, year and cover.
func (library *Library) SaveReleases(ctx context.Context, releases []Release) ([]Release, error) {
	added := []Release{}
	err := library.inTransaction(ctx, func(tx *sql.Tx) error {
		firstSeenAt := library.now()
		for _, release := range releases {
			release.FirstSeenAt = firstSeenAt
			isNew, err := saveRelease(ctx, tx, release)
			if err != nil {
				return err
			}
			if isNew {
				added = append(added, release)
			}
		}
		return nil
	})
	if err != nil {
		return nil, err
	}
	return added, nil
}

func saveRelease(ctx context.Context, tx *sql.Tx, release Release) (bool, error) {
	thumbnails, err := marshalList(release.Thumbnails)
	if err != nil {
		return false, fmt.Errorf("library: %w", err)
	}
	var known int
	err = tx.QueryRowContext(ctx, `SELECT COUNT(*) FROM release WHERE id = ?`, release.ID).Scan(&known)
	if err != nil {
		return false, fmt.Errorf("library: look up release %s: %w", release.ID, err)
	}
	if known > 0 {
		_, err = tx.ExecContext(ctx, `UPDATE release SET title = ?, year = ?, thumbnails = ? WHERE id = ?`,
			release.Title, release.Year, thumbnails, release.ID)
		if err != nil {
			return false, fmt.Errorf("library: update release %s: %w", release.ID, err)
		}
		return false, nil
	}
	_, err = tx.ExecContext(ctx, `INSERT INTO release (id, kind, title, artist_id, artist_name, year, thumbnails, first_seen_at)
		VALUES (?, ?, ?, ?, ?, ?, ?, ?)`,
		release.ID, release.Kind, release.Title, release.ArtistID, release.ArtistName, release.Year, thumbnails,
		FormatTime(release.FirstSeenAt))
	if err != nil {
		return false, fmt.Errorf("library: insert release %s: %w", release.ID, err)
	}
	return true, nil
}

// Releases lists the stored releases that pass filter, the most recently seen
// first and the newest year first among those seen together.
func (library *Library) Releases(ctx context.Context, filter ReleaseFilter) ([]Release, error) {
	since := ""
	if !filter.Since.IsZero() {
		since = FormatTime(filter.Since)
	}
	rows, err := library.db.QueryContext(ctx, `SELECT `+releaseColumns+` FROM release
		WHERE first_seen_at >= ? AND (year = 0 OR year >= ?)
		ORDER BY first_seen_at DESC, year DESC, title`, since, filter.MinYear)
	if err != nil {
		return nil, fmt.Errorf("library: query releases: %w", err)
	}
	return collectReleases(rows)
}

// UnseenReleaseCount counts the releases that pass filter and were not seen.
func (library *Library) UnseenReleaseCount(ctx context.Context, filter ReleaseFilter) (int, error) {
	releases, err := library.Releases(ctx, filter)
	if err != nil {
		return 0, err
	}
	count := 0
	for _, release := range releases {
		if !release.Seen {
			count++
		}
	}
	return count, nil
}

// MarkReleasesSeen marks the releases as looked at; unknown IDs are ignored.
func (library *Library) MarkReleasesSeen(ctx context.Context, ids []string) error {
	return library.inTransaction(ctx, func(tx *sql.Tx) error {
		seenAt := library.timestamp()
		for _, id := range ids {
			_, err := tx.ExecContext(ctx, `UPDATE release SET seen_at = ? WHERE id = ? AND seen_at IS NULL`, seenAt, id)
			if err != nil {
				return fmt.Errorf("library: mark release %s seen: %w", id, err)
			}
		}
		return nil
	})
}

// MarkAllReleasesSeen marks every release as looked at.
func (library *Library) MarkAllReleasesSeen(ctx context.Context) error {
	_, err := library.db.ExecContext(ctx, `UPDATE release SET seen_at = ? WHERE seen_at IS NULL`, library.timestamp())
	if err != nil {
		return fmt.Errorf("library: mark all releases seen: %w", err)
	}
	return nil
}

// TakeReleaseAnnouncements returns the releases that pass filter, are unseen
// and were not announced yet, and marks them announced, so each release is
// announced once.
func (library *Library) TakeReleaseAnnouncements(ctx context.Context, filter ReleaseFilter) ([]Release, error) {
	releases, err := library.Releases(ctx, filter)
	if err != nil {
		return nil, err
	}
	pending := []Release{}
	err = library.inTransaction(ctx, func(tx *sql.Tx) error {
		for _, release := range releases {
			if release.Seen {
				continue
			}
			announced, err := markReleaseAnnounced(ctx, tx, release.ID, library.timestamp())
			if err != nil {
				return err
			}
			if announced {
				pending = append(pending, release)
			}
		}
		return nil
	})
	if err != nil {
		return nil, err
	}
	return pending, nil
}

// markReleaseAnnounced reports whether the release had not been announced before.
func markReleaseAnnounced(ctx context.Context, tx *sql.Tx, id, announcedAt string) (bool, error) {
	result, err := tx.ExecContext(ctx, `UPDATE release SET notified_at = ? WHERE id = ? AND notified_at IS NULL`, announcedAt, id)
	if err != nil {
		return false, fmt.Errorf("library: mark release %s announced: %w", id, err)
	}
	changed, err := result.RowsAffected()
	if err != nil {
		return false, fmt.Errorf("library: mark release %s announced: %w", id, err)
	}
	return changed > 0, nil
}

func collectReleases(rows *sql.Rows) ([]Release, error) {
	defer func() { _ = rows.Close() }()
	releases := []Release{}
	for rows.Next() {
		release, err := scanRelease(rows)
		if err != nil {
			return nil, err
		}
		releases = append(releases, release)
	}
	err := rows.Err()
	if err != nil {
		return nil, fmt.Errorf("library: read releases: %w", err)
	}
	return releases, nil
}

func scanRelease(row rowScanner) (Release, error) {
	var release Release
	var thumbnails, firstSeenAt string
	var seenAt sql.NullString
	err := row.Scan(&release.ID, &release.Kind, &release.Title, &release.ArtistID, &release.ArtistName,
		&release.Year, &thumbnails, &firstSeenAt, &seenAt)
	if err != nil {
		return Release{}, fmt.Errorf("library: scan release: %w", err)
	}
	err = json.Unmarshal([]byte(thumbnails), &release.Thumbnails)
	if err != nil {
		return Release{}, fmt.Errorf("library: decode thumbnails of release %s: %w", release.ID, err)
	}
	release.FirstSeenAt, err = ParseTime(firstSeenAt)
	if err != nil {
		return Release{}, err
	}
	release.Seen = seenAt.Valid
	return release, nil
}
