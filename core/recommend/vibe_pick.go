package recommend

import (
	"context"
	"database/sql"
	"fmt"
	"math"

	"github.com/letsmoe/drift/core/music"
)

// vibeReason explains a song by the phrase it was found for.
func vibeReason(vibe Vibe) Reason {
	return Reason{Kind: ReasonVibe, EntityID: vibe.Phrase, EntityName: vibe.Name, Text: "For “" + vibe.Phrase + "”"}
}

// VibeMix is a named mix built from a phrase.
type VibeMix struct {
	Vibe   Vibe          `json:"vibe"`
	Tracks []music.Track `json:"tracks"`
}

// VibeTracks builds a mix for a phrase such as "rainy sunday": YouTube Music
// searches for the phrase and a few searches derived from its words,
// playlists from search whose titles fit, mined for songs, and the user's own
// liked or played songs that fit the cue words. Taste ranks them with a
// steering taken from the phrase alone (the stored steering is left as it is),
// and disliked, hidden and blocked songs and the excluded ones never appear.
// The call is stateless like EraTracks: the caller keeps the phrase and passes
// the queued and played IDs back in to extend the mix. Catalog calls are
// bounded (see the vibe constants) and cached. With nothing found the error is
// the first failure, else ErrVibeEmpty.
func (e *Engine) VibeTracks(ctx context.Context, request VibeRequest) (VibeMix, error) {
	vibe := InterpretVibe(request.Phrase)
	if vibe.Phrase == "" {
		return VibeMix{}, ErrVibePhrase
	}
	profile, _, err := e.profileAt(ctx, e.now())
	if err != nil {
		return VibeMix{}, err
	}
	plan := newVibePlan(vibe, request, profile)
	plan.fetch(ctx, e)
	owned, err := e.vibeLibraryCandidates(ctx, vibe)
	if err != nil {
		return VibeMix{}, err
	}
	scored := plan.score(append(plan.candidates(), owned...))
	limit := request.Limit
	if limit <= 0 {
		limit = vibeStartLimit
	}
	tracks := tracksOf(rerank(scored, vibe.Steering), limit)
	if len(tracks) > 0 {
		return VibeMix{Vibe: vibe, Tracks: tracks}, nil
	}
	if plan.failure != nil {
		return VibeMix{}, plan.failure
	}
	return VibeMix{}, ErrVibeEmpty
}

// candidates collects the songs every catalog source found.
func (plan *vibePlan) candidates() []candidate {
	reason := vibeReason(plan.vibe)
	found := []candidate{}
	for _, tracks := range plan.songSearches {
		found = append(found, trackCandidates(plan.allowed(firstTracks(tracks, vibeTracksPerSearch)), SourceVibeSearch, vibePriorSearch, reason)...)
	}
	for _, page := range plan.playlistPages {
		if page != nil {
			tracks := plan.allowed(firstTracks(page.Tracks, vibeTracksPerPlaylist))
			found = append(found, trackCandidates(tracks, SourceVibePlaylist, vibePriorPlaylist, reason)...)
		}
	}
	return append(found, trackCandidates(plan.allowed(plan.radio), SourceVibeRadio, vibePriorRadio, reason)...)
}

// allowed drops the tracks whose album is known to be from another decade
// than the named one. Tracks with an unknown year stay: the searches were for
// the decade already.
func (plan *vibePlan) allowed(tracks []music.Track) []music.Track {
	if plan.vibe.Decade == 0 {
		return tracks
	}
	kept := make([]music.Track, 0, len(tracks))
	for _, track := range tracks {
		year := plan.yearOf(albumID(track))
		if year == 0 || EraDecadeOf(year) == plan.vibe.Decade {
			kept = append(kept, track)
		}
	}
	return kept
}

// score ranks the candidates: the extension score (taste, source prior,
// steering of the phrase) plus the bonuses for cue words, loved artists and
// the named decade.
func (plan *vibePlan) score(candidates []candidate) []Item {
	pool := newCandidatePool()
	pool.add(candidates...)
	items := make([]Item, 0, len(candidates))
	for _, proposed := range pool.list() {
		if plan.request.Exclude[proposed.track.VideoID] || plan.profile.excludes(proposed.track) {
			continue
		}
		total := baseScore(proposed, plan.profile, plan.vibe.Steering) + plan.bonus(proposed.track)
		items = append(items, itemOf(proposed, total))
	}
	sortByScore(items)
	return items
}

// bonus is what the vibe adds to a song's score.
func (plan *vibePlan) bonus(track music.Track) float64 {
	total := 0.0
	if fitsCues(track, plan.vibe.Cues) {
		total += vibeCueBonus
	}
	if isLovedArtist(track, plan.profile) {
		total += vibeLovedArtistBonus
	}
	year := plan.yearOf(albumID(track))
	if plan.vibe.Decade != 0 && year != 0 && EraDecadeOf(year) == plan.vibe.Decade {
		total += vibeDecadeBonus
	}
	return total
}

// isLovedArtist reports whether one of the track's artists is a favourite.
func isLovedArtist(track music.Track, profile *Profile) bool {
	for _, artistID := range artistIDsOf(track) {
		if profile.Artists[artistID] >= vibeLovedArtistAffinity {
			return true
		}
	}
	return false
}

// textWordsOf lists the lower-case words of a track's title, album and artists.
func textWordsOf(track music.Track) []string {
	text := track.Title
	if track.Album != nil {
		text += " " + track.Album.Name
	}
	for _, artist := range track.Artists {
		text += " " + artist.Name
	}
	return wordsOf(text)
}

// fitsCues reports whether a word of the track's title, album or artists is
// one of the cue words.
func fitsCues(track music.Track, cues []string) bool {
	if len(cues) == 0 {
		return false
	}
	wanted := wordSet(cues...)
	for _, word := range textWordsOf(track) {
		if wanted[word] {
			return true
		}
	}
	return false
}

// fitsEnergy reports whether the track's title cues lean the same way as a
// calm or energetic phrase.
func fitsEnergy(track music.Track, steering Steering) bool {
	if math.Abs(steering.Energy) < vibeEnergyThreshold {
		return false
	}
	return energyOf(track)*steering.Energy > 0
}

// fitsVibe reports whether one of the user's own songs fits the vibe.
func fitsVibe(track music.Track, vibe Vibe) bool {
	return fitsCues(track, vibe.Cues) || fitsEnergy(track, vibe.Steering)
}

// ownedSongsQuery lists liked or completed songs, the most recently played
// first, without disliked ones.
const ownedSongsQuery = `SELECT t.video_id FROM track t
	WHERE t.kind = 'song'
	  AND (EXISTS (SELECT 1 FROM track_rating r WHERE r.video_id = t.video_id AND r.rating = 1)
	    OR EXISTS (SELECT 1 FROM play p WHERE p.video_id = t.video_id
	      AND (p.completed = 1 OR (p.duration_seconds > 0 AND p.progress_seconds >= p.duration_seconds * ?))))
	  AND NOT EXISTS (SELECT 1 FROM track_rating r WHERE r.video_id = t.video_id AND r.rating = -1)
	ORDER BY COALESCE((SELECT MAX(p.started_at) FROM play p WHERE p.video_id = t.video_id), '') DESC, t.video_id
	LIMIT ?`

// vibeLibraryCandidates proposes the user's own liked or played songs whose
// title, album or artist fit the vibe.
func (e *Engine) vibeLibraryCandidates(ctx context.Context, vibe Vibe) ([]candidate, error) {
	videoIDs := []string{}
	err := e.queryRows(ctx, ownedSongsQuery, []any{completedFraction, vibeLibraryScan}, func(rows *sql.Rows) error {
		var videoID string
		scanErr := rows.Scan(&videoID)
		videoIDs = append(videoIDs, videoID)
		return wrapScan(scanErr)
	})
	if err != nil {
		return nil, err
	}
	stored, err := e.library.Tracks(ctx, videoIDs)
	if err != nil {
		return nil, fmt.Errorf("recommend: load vibe tracks: %w", err)
	}
	return trackCandidates(fittingTracks(videoIDs, stored, vibe), SourceVibeLibrary, vibePriorLibrary, vibeReason(vibe)), nil
}

// fittingTracks keeps the first vibeLibraryLimit stored tracks that fit.
func fittingTracks(videoIDs []string, stored map[string]music.Track, vibe Vibe) []music.Track {
	fitting := []music.Track{}
	for _, videoID := range videoIDs {
		track, found := stored[videoID]
		if !found || !fitsVibe(track, vibe) {
			continue
		}
		fitting = append(fitting, track)
		if len(fitting) == vibeLibraryLimit {
			break
		}
	}
	return fitting
}
