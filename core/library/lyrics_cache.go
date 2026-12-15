package library

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"fmt"
	"time"

	"github.com/letsmoe/drift/core/music"
)

const (
	// lyricsFoundTTL is how long looked-up lyrics are kept; lyrics rarely change.
	lyricsFoundTTL = 30 * 24 * time.Hour
	// lyricsMissingTTL is how long "no lyrics" is believed, so a miss is not asked on every play.
	lyricsMissingTTL = 24 * time.Hour
)

// LyricsEntry is what a lyrics lookup answered: lyrics, or that no source has any.
type LyricsEntry struct {
	Lyrics music.Lyrics
	Found  bool
}

// downloadedVideoCondition holds for rows whose video is fully downloaded; those
// keep their lyrics past the expiry so they stay readable offline.
const downloadedVideoCondition = `video_id IN (SELECT video_id FROM download WHERE state = 'done')`

// CachedLyrics returns the remembered answer for videoID. withLRCLIB says whether
// LRCLIB is allowed: an answer looked up without it does not answer a request with
// it, except synced YouTube lyrics, which LRCLIB could not improve on. Expired rows
// do not count unless the video is downloaded.
func (library *Library) CachedLyrics(ctx context.Context, videoID string, withLRCLIB bool) (LyricsEntry, bool, error) {
	entry, found, err := library.readLyricsRow(ctx, videoID, withLRCLIB, false)
	if err != nil || found || !withLRCLIB {
		return entry, found, err
	}
	plain, found, err := library.readLyricsRow(ctx, videoID, false, false)
	if err != nil || !found {
		return LyricsEntry{}, false, err
	}
	if plain.Found && plain.Lyrics.Synced {
		return plain, true, nil
	}
	return LyricsEntry{}, false, nil
}

// StaleLyrics returns any remembered lyrics for videoID, expired or not, for when
// the network fails. A request without LRCLIB never gets LRCLIB's lyrics.
func (library *Library) StaleLyrics(ctx context.Context, videoID string, withLRCLIB bool) (LyricsEntry, bool, error) {
	if withLRCLIB {
		entry, found, err := library.readLyricsRow(ctx, videoID, true, true)
		if err != nil || (found && entry.Found) {
			return entry, found && entry.Found, err
		}
	}
	entry, found, err := library.readLyricsRow(ctx, videoID, false, true)
	return entry, found && entry.Found, err
}

func (library *Library) readLyricsRow(ctx context.Context, videoID string, withLRCLIB bool, includeExpired bool) (LyricsEntry, bool, error) {
	query := `SELECT found, lyrics FROM lyrics WHERE video_id = ? AND with_lrclib = ?`
	arguments := []any{videoID, boolToInt(withLRCLIB)}
	if !includeExpired {
		query += ` AND (expires_at > ? OR ` + downloadedVideoCondition + `)`
		arguments = append(arguments, library.timestamp())
	}
	var foundFlag int
	var encoded string
	err := library.db.QueryRowContext(ctx, query, arguments...).Scan(&foundFlag, &encoded)
	if errors.Is(err, sql.ErrNoRows) {
		return LyricsEntry{}, false, nil
	}
	if err != nil {
		return LyricsEntry{}, false, fmt.Errorf("library: read lyrics %q: %w", videoID, err)
	}
	entry := LyricsEntry{Found: foundFlag == 1}
	if !entry.Found {
		return entry, true, nil
	}
	err = json.Unmarshal([]byte(encoded), &entry.Lyrics)
	if err != nil {
		return LyricsEntry{}, false, fmt.Errorf("library: decode lyrics %q: %w", videoID, err)
	}
	return entry, true, nil
}

// StoreLyrics remembers the answer of a lookup made with or without LRCLIB.
func (library *Library) StoreLyrics(ctx context.Context, videoID string, withLRCLIB bool, entry LyricsEntry) error {
	encoded := ""
	timeToLive := lyricsMissingTTL
	if entry.Found {
		bytes, err := json.Marshal(entry.Lyrics)
		if err != nil {
			return fmt.Errorf("library: encode lyrics %q: %w", videoID, err)
		}
		encoded = string(bytes)
		timeToLive = lyricsFoundTTL
	}
	now := library.now()
	_, err := library.db.ExecContext(ctx, `INSERT INTO lyrics (video_id, with_lrclib, found, lyrics, fetched_at, expires_at)
		VALUES (?, ?, ?, ?, ?, ?)
		ON CONFLICT (video_id, with_lrclib) DO UPDATE SET found = excluded.found, lyrics = excluded.lyrics,
			fetched_at = excluded.fetched_at, expires_at = excluded.expires_at`,
		videoID, boolToInt(withLRCLIB), boolToInt(entry.Found), encoded, FormatTime(now), FormatTime(now.Add(timeToLive)))
	if err != nil {
		return fmt.Errorf("library: write lyrics %q: %w", videoID, err)
	}
	return nil
}

func boolToInt(value bool) int {
	if value {
		return 1
	}
	return 0
}

func (library *Library) purgeExpiredLyrics(ctx context.Context) error {
	_, err := library.db.ExecContext(ctx, `DELETE FROM lyrics WHERE expires_at <= ? AND NOT (`+downloadedVideoCondition+`)`,
		library.timestamp())
	if err != nil {
		return fmt.Errorf("library: purge lyrics: %w", err)
	}
	return nil
}
