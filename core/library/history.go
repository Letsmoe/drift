package library

import (
	"context"
	"fmt"
	"strconv"
	"strings"
	"time"

	"github.com/letsmoe/drift/core/music"
)

const (
	defaultHistoryLimit = 50
	maximumHistoryLimit = 200
)

// PlayedTrack is one entry of the listening history: a track and when it was played.
// Plays of the same track that follow each other are collapsed into one entry, so
// repeating a song does not fill the history with it.
type PlayedTrack struct {
	// PlayID identifies the most recent of the collapsed plays; it is unique per entry.
	PlayID int64          `json:"playId"`
	Track  music.Track    `json:"track"`
	Kind   music.ItemKind `json:"kind"`
	// PlayedAt is when the most recent of the collapsed plays began.
	PlayedAt time.Time `json:"playedAt"`
	// ProgressSeconds and Completed describe that most recent play.
	ProgressSeconds int  `json:"progressSeconds"`
	Completed       bool `json:"completed"`
	// PlayCount is how many consecutive plays the entry stands for.
	PlayCount int `json:"playCount"`
}

// HistoryOptions selects a window of the listening history. Since and Until are optional
// bounds on when a play began (Since inclusive, Until exclusive), so a recap of a week or
// a month reads the same pages as the history screen.
type HistoryOptions struct {
	// Limit is the number of entries per page; zero means 50, at most 200.
	Limit int
	// Cursor is the HistoryPage.Cursor of the previous page; empty starts at the newest play.
	Cursor string
	Since  time.Time
	Until  time.Time
}

// HistoryPage is one page of the listening history, the newest play first.
type HistoryPage struct {
	Entries []PlayedTrack `json:"entries"`
	// Cursor continues after this page; empty when there is nothing older.
	Cursor string `json:"cursor"`
}

// playedRow is one row of the play table joined with its track.
type playedRow struct {
	playID          int64
	startedAt       string
	progressSeconds int
	completed       bool
	kind            string
	track           music.Track
}

// historyGroup collects the consecutive plays of one track into an entry.
type historyGroup struct {
	entry PlayedTrack
	// lastCursor positions after the oldest play of the group.
	lastCursor string
}

// History lists the plays, newest first, collapsing consecutive plays of the same track.
// Plays written by other installs' synced history are included.
func (library *Library) History(ctx context.Context, options HistoryOptions) (HistoryPage, error) {
	limit := historyLimit(options.Limit)
	query, arguments, err := historyQuery(options)
	if err != nil {
		return HistoryPage{}, err
	}
	rows, err := library.db.QueryContext(ctx, query, arguments...)
	if err != nil {
		return HistoryPage{}, fmt.Errorf("library: query history: %w", err)
	}
	defer func() { _ = rows.Close() }()

	builder := historyPageBuilder{limit: limit, page: HistoryPage{Entries: []PlayedTrack{}}}
	for rows.Next() {
		row, err := scanPlayedRow(rows)
		if err != nil {
			return HistoryPage{}, fmt.Errorf("library: %w", err)
		}
		isFull, err := builder.accept(row)
		if err != nil {
			return HistoryPage{}, err
		}
		if isFull {
			return builder.page, nil
		}
	}
	err = rows.Err()
	if err != nil {
		return HistoryPage{}, fmt.Errorf("library: read history: %w", err)
	}
	return builder.finish(), nil
}

// historyPageBuilder turns plays, newest first, into entries until the page is full.
type historyPageBuilder struct {
	limit   int
	page    HistoryPage
	current *historyGroup
}

// accept adds a play and reports whether the page is complete: that is the case once the
// first play of the entry after the last one is seen, so a repeat is never split.
func (builder *historyPageBuilder) accept(row playedRow) (bool, error) {
	if builder.current != nil && builder.current.entry.Track.VideoID == row.track.VideoID {
		builder.current.add(row)
		return false, nil
	}
	if builder.current != nil {
		builder.page.Entries = append(builder.page.Entries, builder.current.entry)
		builder.page.Cursor = builder.current.lastCursor
	}
	if len(builder.page.Entries) == builder.limit {
		return true, nil
	}
	var err error
	builder.current, err = newHistoryGroup(row)
	return false, err
}

// finish closes the last entry once the plays ran out; there is no older page.
func (builder *historyPageBuilder) finish() HistoryPage {
	if builder.current != nil {
		builder.page.Entries = append(builder.page.Entries, builder.current.entry)
	}
	builder.page.Cursor = ""
	return builder.page
}

func historyLimit(requested int) int {
	if requested <= 0 {
		return defaultHistoryLimit
	}
	return min(requested, maximumHistoryLimit)
}

func historyQuery(options HistoryOptions) (string, []any, error) {
	conditions := []string{}
	arguments := []any{}
	if options.Cursor != "" {
		startedAt, playID, err := parseHistoryCursor(options.Cursor)
		if err != nil {
			return "", nil, err
		}
		conditions = append(conditions, "(p.started_at < ? OR (p.started_at = ? AND p.id < ?))")
		arguments = append(arguments, startedAt, startedAt, playID)
	}
	if !options.Since.IsZero() {
		conditions = append(conditions, "p.started_at >= ?")
		arguments = append(arguments, FormatTime(options.Since))
	}
	if !options.Until.IsZero() {
		conditions = append(conditions, "p.started_at < ?")
		arguments = append(arguments, FormatTime(options.Until))
	}
	query := `SELECT p.id, p.started_at, p.progress_seconds, p.completed, t.kind, ` + trackColumns + `
		FROM play p JOIN track t ON t.video_id = p.video_id`
	if len(conditions) > 0 {
		query += " WHERE " + strings.Join(conditions, " AND ")
	}
	query += " ORDER BY p.started_at DESC, p.id DESC"
	return query, arguments, nil
}

func scanPlayedRow(rows rowScanner) (playedRow, error) {
	var row playedRow
	var err error
	row.track, err = scanTrack(rows, &row.playID, &row.startedAt, &row.progressSeconds, &row.completed, &row.kind)
	return row, err
}

func newHistoryGroup(row playedRow) (*historyGroup, error) {
	playedAt, err := ParseTime(row.startedAt)
	if err != nil {
		return nil, err
	}
	group := &historyGroup{entry: PlayedTrack{
		PlayID:          row.playID,
		Track:           row.track,
		Kind:            music.ItemKind(row.kind),
		PlayedAt:        playedAt,
		ProgressSeconds: row.progressSeconds,
		Completed:       row.completed,
		PlayCount:       1,
	}}
	group.lastCursor = historyCursor(row)
	return group, nil
}

func (group *historyGroup) add(row playedRow) {
	group.entry.PlayCount++
	group.lastCursor = historyCursor(row)
}

// historyCursor is "<started_at>|<play id>": plays are ordered by that pair.
func historyCursor(row playedRow) string {
	return row.startedAt + "|" + strconv.FormatInt(row.playID, 10)
}

func parseHistoryCursor(cursor string) (string, int64, error) {
	startedAt, playIDText, found := strings.Cut(cursor, "|")
	if !found {
		return "", 0, fmt.Errorf("library: invalid history cursor %q", cursor)
	}
	playID, err := strconv.ParseInt(playIDText, 10, 64)
	if err != nil {
		return "", 0, fmt.Errorf("library: invalid history cursor %q: %w", cursor, err)
	}
	return startedAt, playID, nil
}
