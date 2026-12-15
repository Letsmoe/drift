package library

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"fmt"
	"strings"
	"time"

	"github.com/letsmoe/drift/core/music"
)

// SmartPlaylist is a playlist defined by rules. Its tracks are not stored: they
// are worked out from the library whenever they are asked for.
type SmartPlaylist struct {
	ID        string     `json:"id"`
	Name      string     `json:"name"`
	Rules     SmartRules `json:"rules"`
	CreatedAt time.Time  `json:"createdAt"`
	UpdatedAt time.Time  `json:"updatedAt"`
}

// SmartPlaylistPage is a smart playlist with the tracks its rules select now.
type SmartPlaylistPage struct {
	SmartPlaylist
	Tracks []music.Track `json:"tracks"`
}

// SmartPlaylistSummary is a smart playlist as listed. Smart is always true, so
// a client that mixes it into a list of playlists can tell them apart.
type SmartPlaylistSummary struct {
	ID         string            `json:"id"`
	Name       string            `json:"name"`
	Rules      SmartRules        `json:"rules"`
	Smart      bool              `json:"smart"`
	TrackCount int               `json:"trackCount"`
	Thumbnails []music.Thumbnail `json:"thumbnails"`
	UpdatedAt  time.Time         `json:"updatedAt"`
}

// CreateSmartPlaylist stores a new smart playlist; rules are completed with their defaults.
func (library *Library) CreateSmartPlaylist(ctx context.Context, name string, rules SmartRules) (SmartPlaylist, error) {
	trimmedName, normalized, err := checkSmartPlaylist(name, rules)
	if err != nil {
		return SmartPlaylist{}, err
	}
	identifier, err := newPlaylistID()
	if err != nil {
		return SmartPlaylist{}, err
	}
	encodedRules, err := json.Marshal(normalized)
	if err != nil {
		return SmartPlaylist{}, fmt.Errorf("library: encode smart playlist rules: %w", err)
	}
	now := library.now().UTC().Truncate(time.Millisecond)
	_, err = library.db.ExecContext(ctx,
		`INSERT INTO smart_playlist (id, name, rules, created_at, updated_at) VALUES (?, ?, ?, ?, ?)`,
		identifier, trimmedName, string(encodedRules), FormatTime(now), FormatTime(now))
	if err != nil {
		return SmartPlaylist{}, fmt.Errorf("library: create smart playlist: %w", err)
	}
	library.emitChange(ctx, Change{Kind: ChangeSmartPlaylist, ID: identifier})
	return SmartPlaylist{ID: identifier, Name: trimmedName, Rules: normalized, CreatedAt: now, UpdatedAt: now}, nil
}

func checkSmartPlaylist(name string, rules SmartRules) (string, SmartRules, error) {
	trimmedName := strings.TrimSpace(name)
	if trimmedName == "" {
		return "", SmartRules{}, errors.New("library: a smart playlist needs a name")
	}
	normalized, err := rules.normalized()
	if err != nil {
		return "", SmartRules{}, err
	}
	return trimmedName, normalized, nil
}

// UpdateSmartPlaylist replaces a smart playlist's name and rules.
func (library *Library) UpdateSmartPlaylist(ctx context.Context, id, name string, rules SmartRules) error {
	trimmedName, normalized, err := checkSmartPlaylist(name, rules)
	if err != nil {
		return err
	}
	encodedRules, err := json.Marshal(normalized)
	if err != nil {
		return fmt.Errorf("library: encode smart playlist rules: %w", err)
	}
	result, err := library.db.ExecContext(ctx, `UPDATE smart_playlist SET name = ?, rules = ?, updated_at = ? WHERE id = ?`,
		trimmedName, string(encodedRules), library.timestamp(), id)
	if err != nil {
		return fmt.Errorf("library: update smart playlist %s: %w", id, err)
	}
	err = requireAffected(result, "smart playlist "+id)
	return library.notifyChange(ctx, err, Change{Kind: ChangeSmartPlaylist, ID: id})
}

// DeleteSmartPlaylist removes a smart playlist.
func (library *Library) DeleteSmartPlaylist(ctx context.Context, id string) error {
	result, err := library.db.ExecContext(ctx, `DELETE FROM smart_playlist WHERE id = ?`, id)
	if err != nil {
		return fmt.Errorf("library: delete smart playlist %s: %w", id, err)
	}
	err = requireAffected(result, "smart playlist "+id)
	return library.notifyChange(ctx, err, Change{Kind: ChangeSmartPlaylist, ID: id})
}

// SmartPlaylists lists every smart playlist, the most recently changed first, each
// with the number of tracks it selects and the cover of the first.
func (library *Library) SmartPlaylists(ctx context.Context) ([]SmartPlaylistSummary, error) {
	stored, err := library.storedSmartPlaylists(ctx)
	if err != nil {
		return nil, err
	}
	summaries := make([]SmartPlaylistSummary, 0, len(stored))
	for _, playlist := range stored {
		tracks, err := library.evaluateNormalized(ctx, playlist.Rules)
		if err != nil {
			return nil, err
		}
		summaries = append(summaries, summarizeSmartPlaylist(playlist, tracks))
	}
	return summaries, nil
}

func summarizeSmartPlaylist(playlist SmartPlaylist, tracks []music.Track) SmartPlaylistSummary {
	thumbnails := []music.Thumbnail{}
	if len(tracks) > 0 && tracks[0].Thumbnails != nil {
		thumbnails = tracks[0].Thumbnails
	}
	return SmartPlaylistSummary{
		ID:         playlist.ID,
		Name:       playlist.Name,
		Rules:      playlist.Rules,
		Smart:      true,
		TrackCount: len(tracks),
		Thumbnails: thumbnails,
		UpdatedAt:  playlist.UpdatedAt,
	}
}

func (library *Library) storedSmartPlaylists(ctx context.Context) ([]SmartPlaylist, error) {
	rows, err := library.db.QueryContext(ctx, `SELECT id, name, rules, created_at, updated_at FROM smart_playlist
		ORDER BY updated_at DESC, created_at DESC, id`)
	if err != nil {
		return nil, fmt.Errorf("library: query smart playlists: %w", err)
	}
	defer func() { _ = rows.Close() }()
	playlists := []SmartPlaylist{}
	for rows.Next() {
		playlist, err := scanSmartPlaylist(rows)
		if err != nil {
			return nil, fmt.Errorf("library: %w", err)
		}
		playlists = append(playlists, playlist)
	}
	err = rows.Err()
	if err != nil {
		return nil, fmt.Errorf("library: read smart playlists: %w", err)
	}
	return playlists, nil
}

func scanSmartPlaylist(row rowScanner) (SmartPlaylist, error) {
	var playlist SmartPlaylist
	var encodedRules, createdAt, updatedAt string
	err := row.Scan(&playlist.ID, &playlist.Name, &encodedRules, &createdAt, &updatedAt)
	if err != nil {
		return SmartPlaylist{}, fmt.Errorf("scan smart playlist: %w", err)
	}
	err = json.Unmarshal([]byte(encodedRules), &playlist.Rules)
	if err != nil {
		return SmartPlaylist{}, fmt.Errorf("decode rules of smart playlist %s: %w", playlist.ID, err)
	}
	playlist.CreatedAt, err = ParseTime(createdAt)
	if err != nil {
		return SmartPlaylist{}, err
	}
	playlist.UpdatedAt, err = ParseTime(updatedAt)
	if err != nil {
		return SmartPlaylist{}, err
	}
	return playlist, nil
}

// SmartPlaylistRules loads one smart playlist without evaluating it.
func (library *Library) SmartPlaylistRules(ctx context.Context, id string) (SmartPlaylist, error) {
	row := library.db.QueryRowContext(ctx, `SELECT id, name, rules, created_at, updated_at FROM smart_playlist WHERE id = ?`, id)
	playlist, err := scanSmartPlaylist(row)
	if errors.Is(err, sql.ErrNoRows) {
		return SmartPlaylist{}, fmt.Errorf("library: smart playlist %s: %w", id, ErrNotFound)
	}
	if err != nil {
		return SmartPlaylist{}, fmt.Errorf("library: load smart playlist %s: %w", id, err)
	}
	return playlist, nil
}

// SmartPlaylistPage loads one smart playlist with the tracks its rules select now.
func (library *Library) SmartPlaylistPage(ctx context.Context, id string) (SmartPlaylistPage, error) {
	playlist, err := library.SmartPlaylistRules(ctx, id)
	if err != nil {
		return SmartPlaylistPage{}, err
	}
	tracks, err := library.evaluateNormalized(ctx, playlist.Rules)
	if err != nil {
		return SmartPlaylistPage{}, err
	}
	return SmartPlaylistPage{SmartPlaylist: playlist, Tracks: tracks}, nil
}
