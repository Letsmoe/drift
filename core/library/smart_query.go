package library

import (
	"context"
	"fmt"
	"hash/fnv"
	"slices"
	"strings"
	"time"

	"github.com/letsmoe/drift/core/music"
)

const (
	hoursPerDay = 24
	// countedPlay is a play that got somewhere: it finished or ran for 30 seconds, so a skip does not count.
	countedPlay = `(p.completed = 1 OR p.progress_seconds >= 30)`
	// smartUniverse is every song the user has a relationship with: liked, in a playlist or played, and neither
	// disliked nor hidden (the song itself or any of its artists).
	smartUniverse = `t.kind = 'song'
		AND NOT EXISTS (SELECT 1 FROM track_rating d WHERE d.video_id = t.video_id AND d.rating = -1)
		AND NOT EXISTS (SELECT 1 FROM recommendation_block b WHERE b.kind = 'track' AND b.id = t.video_id)
		AND NOT EXISTS (SELECT 1 FROM recommendation_block b, json_each(t.artists) a
			WHERE b.kind = 'artist' AND b.id = json_extract(a.value, '$.id'))
		AND (EXISTS (SELECT 1 FROM track_rating l WHERE l.video_id = t.video_id AND l.rating = 1)
			OR EXISTS (SELECT 1 FROM playlist_entry e WHERE e.video_id = t.video_id)
			OR EXISTS (SELECT 1 FROM play p WHERE p.video_id = t.video_id))`
	firstArtistKey = `COALESCE(NULLIF(json_extract(%s.artists, '$[0].id'), ''), json_extract(%s.artists, '$[0].name'))`
)

// smartClause is a piece of a WHERE clause with its arguments.
type smartClause struct {
	sql       string
	arguments []any
}

// EvaluateSmartRules returns the tracks the rules select, in the order of their sort.
// Rules that are not valid are an error.
func (library *Library) EvaluateSmartRules(ctx context.Context, rules SmartRules) ([]music.Track, error) {
	normalized, err := rules.normalized()
	if err != nil {
		return nil, err
	}
	return library.evaluateNormalized(ctx, normalized)
}

// CountSmartRules returns how many tracks the rules select, at most their limit.
func (library *Library) CountSmartRules(ctx context.Context, rules SmartRules) (int, error) {
	normalized, err := rules.normalized()
	if err != nil {
		return 0, err
	}
	where, arguments, err := library.smartWhere(normalized)
	if err != nil {
		return 0, err
	}
	var matches int
	err = library.db.QueryRowContext(ctx, `SELECT COUNT(*) FROM track t WHERE `+where, arguments...).Scan(&matches)
	if err != nil {
		return 0, fmt.Errorf("library: count smart playlist tracks: %w", err)
	}
	return min(matches, normalized.Limit), nil
}

func (library *Library) evaluateNormalized(ctx context.Context, rules SmartRules) ([]music.Track, error) {
	where, arguments, err := library.smartWhere(rules)
	if err != nil {
		return nil, err
	}
	query := `SELECT ` + trackColumns + ` FROM track t WHERE ` + where + ` ORDER BY ` + smartOrder(rules.Sort)
	if rules.Sort != SmartSortRandom {
		query += ` LIMIT ?`
		arguments = append(arguments, rules.Limit)
	}
	rows, err := library.db.QueryContext(ctx, query, arguments...)
	if err != nil {
		return nil, fmt.Errorf("library: query smart playlist tracks: %w", err)
	}
	tracks, err := scanTracks(rows)
	if err != nil {
		return nil, fmt.Errorf("library: %w", err)
	}
	if rules.Sort == SmartSortRandom {
		return library.shuffledForToday(tracks, rules.Limit), nil
	}
	return tracks, nil
}

// shuffledForToday orders tracks by a hash of the day and the video, so the same
// day gives the same order and the next day a different one.
func (library *Library) shuffledForToday(tracks []music.Track, limit int) []music.Track {
	day := library.now().UTC().Format(time.DateOnly)
	keys := make(map[string]uint64, len(tracks))
	for _, track := range tracks {
		hasher := fnv.New64a()
		_, _ = hasher.Write([]byte(day + "/" + track.VideoID))
		keys[track.VideoID] = hasher.Sum64()
	}
	slices.SortFunc(tracks, func(first, second music.Track) int {
		return compareKeys(keys[first.VideoID], keys[second.VideoID])
	})
	return tracks[:min(limit, len(tracks))]
}

func compareKeys(first, second uint64) int {
	if first < second {
		return -1
	}
	if first > second {
		return 1
	}
	return 0
}

// smartWhere builds the WHERE clause: the universe, and the conditions joined by the match mode.
func (library *Library) smartWhere(rules SmartRules) (string, []any, error) {
	now := library.now()
	clauses := make([]smartClause, 0, len(rules.Conditions))
	for _, condition := range rules.Conditions {
		clause, err := conditionClause(condition, now)
		if err != nil {
			return "", nil, err
		}
		clauses = append(clauses, clause)
	}
	if len(clauses) == 0 {
		return smartUniverse, nil, nil
	}
	joiner := " AND "
	if rules.Match == SmartMatchAny {
		joiner = " OR "
	}
	parts := make([]string, 0, len(clauses))
	arguments := []any{}
	for _, clause := range clauses {
		parts = append(parts, "("+clause.sql+")")
		arguments = append(arguments, clause.arguments...)
	}
	return smartUniverse + " AND (" + strings.Join(parts, joiner) + ")", arguments, nil
}

func smartOrder(sort SmartSort) string {
	switch sort {
	case SmartSortRecentlyPlayed:
		return `(SELECT MAX(p.started_at) FROM play p WHERE p.video_id = t.video_id AND ` + countedPlay + `) DESC, t.video_id`
	case SmartSortRecentlyLiked:
		return `(SELECT l.updated_at FROM track_rating l WHERE l.video_id = t.video_id AND l.rating = 1) DESC, t.video_id`
	case SmartSortTitle:
		return `lower(t.title), t.video_id`
	case SmartSortRandom:
		return `t.video_id`
	default:
		return `(SELECT COUNT(*) FROM play p WHERE p.video_id = t.video_id AND ` + countedPlay + `) DESC,
			(SELECT MAX(p.started_at) FROM play p WHERE p.video_id = t.video_id AND ` + countedPlay + `) DESC, t.video_id`
	}
}

func conditionClause(condition SmartCondition, now time.Time) (smartClause, error) {
	switch condition.Kind {
	case SmartLiked:
		return smartClause{sql: `EXISTS (SELECT 1 FROM track_rating l WHERE l.video_id = t.video_id AND l.rating = 1)`}, nil
	case SmartNotPlayedForDays:
		return smartClause{
			sql:       `NOT EXISTS (SELECT 1 FROM play p WHERE p.video_id = t.video_id AND ` + countedPlay + ` AND p.started_at >= ?)`,
			arguments: []any{daysAgo(now, condition.Days)},
		}, nil
	case SmartPlayedInLastDays:
		return smartClause{
			sql:       `EXISTS (SELECT 1 FROM play p WHERE p.video_id = t.video_id AND ` + countedPlay + ` AND p.started_at >= ?)`,
			arguments: []any{daysAgo(now, condition.Days)},
		}, nil
	case SmartPlayedAtLeast:
		return playedAtLeastClause(condition, now), nil
	case SmartAddedInLastDays:
		return addedInLastDaysClause(condition, now), nil
	case SmartArtistIs, SmartArtistIsNot:
		return artistClause(condition), nil
	case SmartArtistPlayedUnder:
		return artistPlayedUnderClause(condition, now), nil
	case SmartAlbumIs:
		return albumClause(condition), nil
	case SmartDurationUnder:
		return smartClause{sql: `t.duration_seconds > 0 AND t.duration_seconds < ?`, arguments: []any{condition.Seconds}}, nil
	case SmartDurationOver:
		return smartClause{sql: `t.duration_seconds > ?`, arguments: []any{condition.Seconds}}, nil
	case SmartInPlaylist, SmartNotInPlaylist:
		return playlistClause(condition), nil
	default:
		return smartClause{}, fmt.Errorf("%w: unknown kind %q", ErrInvalidSmartRules, condition.Kind)
	}
}

// daysAgo is the cutoff of a window of days, as stored timestamps are written.
func daysAgo(now time.Time, days int) string {
	return FormatTime(now.Add(-time.Duration(days) * hoursPerDay * time.Hour))
}

func playedAtLeastClause(condition SmartCondition, now time.Time) smartClause {
	sql := `(SELECT COUNT(*) FROM play p WHERE p.video_id = t.video_id AND ` + countedPlay
	arguments := []any{}
	if condition.Days > 0 {
		sql += ` AND p.started_at >= ?`
		arguments = append(arguments, daysAgo(now, condition.Days))
	}
	arguments = append(arguments, condition.Count)
	return smartClause{sql: sql + `) >= ?`, arguments: arguments}
}

func addedInLastDaysClause(condition SmartCondition, now time.Time) smartClause {
	cutoff := daysAgo(now, condition.Days)
	return smartClause{
		sql: `EXISTS (SELECT 1 FROM track_rating l WHERE l.video_id = t.video_id AND l.rating = 1 AND l.updated_at >= ?)
			OR EXISTS (SELECT 1 FROM playlist_entry e WHERE e.video_id = t.video_id AND e.added_at >= ?)`,
		arguments: []any{cutoff, cutoff},
	}
}

func artistClause(condition SmartCondition) smartClause {
	matchSQL := `lower(json_extract(a.value, '$.name')) = lower(?)`
	matchArgument := strings.TrimSpace(condition.Target.Name)
	if condition.Target.ID != "" {
		matchSQL = `json_extract(a.value, '$.id') = ?`
		matchArgument = condition.Target.ID
	}
	sql := `EXISTS (SELECT 1 FROM json_each(t.artists) a WHERE ` + matchSQL + `)`
	if condition.Kind == SmartArtistIsNot {
		sql = `NOT ` + sql
	}
	return smartClause{sql: sql, arguments: []any{matchArgument}}
}

func albumClause(condition SmartCondition) smartClause {
	if condition.Target.ID != "" {
		return smartClause{sql: `t.album_id = ?`, arguments: []any{condition.Target.ID}}
	}
	return smartClause{sql: `lower(t.album_name) = lower(?)`, arguments: []any{strings.TrimSpace(condition.Target.Name)}}
}

func artistPlayedUnderClause(condition SmartCondition, now time.Time) smartClause {
	sameArtist := fmt.Sprintf(firstArtistKey, "pt", "pt") + ` = ` + fmt.Sprintf(firstArtistKey, "t", "t")
	sql := `(SELECT COUNT(*) FROM play p JOIN track pt ON pt.video_id = p.video_id
		WHERE ` + countedPlay + ` AND ` + sameArtist
	arguments := []any{}
	if condition.Days > 0 {
		sql += ` AND p.started_at >= ?`
		arguments = append(arguments, daysAgo(now, condition.Days))
	}
	arguments = append(arguments, condition.Count)
	return smartClause{sql: sql + `) < ?`, arguments: arguments}
}

func playlistClause(condition SmartCondition) smartClause {
	sql := `EXISTS (SELECT 1 FROM playlist_entry e WHERE e.video_id = t.video_id AND e.playlist_id = ?)`
	if condition.Kind == SmartNotInPlaylist {
		sql = `NOT ` + sql
	}
	return smartClause{sql: sql, arguments: []any{condition.Target.ID}}
}
