package library

import (
	"context"
	"fmt"
	"time"

	"github.com/letsmoe/drift/core/music"
)

// MostPlayedSongs returns the songs listened to the longest between since and until, the
// most listened first, at most limit of them. Listening time is measured like in a recap,
// and podcast episodes are left out. A limit of zero or less returns nothing.
func (library *Library) MostPlayedSongs(ctx context.Context, since, until time.Time, limit int) ([]music.Track, error) {
	if limit <= 0 {
		return []music.Track{}, nil
	}
	stats, err := library.recapTrackStats(ctx, since, until)
	if err != nil {
		return nil, err
	}
	songs := rankedSongStats(stats)
	tracks := make([]music.Track, 0, min(limit, len(songs)))
	for _, song := range songs[:min(limit, len(songs))] {
		tracks = append(tracks, song.track)
	}
	return tracks, nil
}

// LikedTracksSince returns the tracks liked at or after since, the most recent like first.
func (library *Library) LikedTracksSince(ctx context.Context, since time.Time) ([]music.Track, error) {
	rows, err := library.db.QueryContext(ctx, `SELECT `+trackColumns+` FROM track_rating r
		JOIN track t ON t.video_id = r.video_id
		WHERE r.rating = 1 AND r.updated_at >= ?
		ORDER BY r.updated_at DESC, r.rowid DESC`, FormatTime(since))
	if err != nil {
		return nil, fmt.Errorf("library: query recently liked tracks: %w", err)
	}
	tracks, err := scanTracks(rows)
	if err != nil {
		return nil, fmt.Errorf("library: %w", err)
	}
	return tracks, nil
}
