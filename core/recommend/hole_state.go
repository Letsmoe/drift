package recommend

import (
	"context"
	"math"
	"slices"
	"sort"
	"time"

	"github.com/letsmoe/drift/core/music"
)

// holeState is what one pass over a hole reads about the user, plus what the
// chain already uses.
type holeState struct {
	profile    *Profile
	steering   Steering
	lastPlayed map[string]time.Time
	// usedArtists and usedTracks are those of the steps so far, so the chain
	// never visits an artist or repeats a song.
	usedArtists map[string]bool
	usedTracks  map[string]bool
}

// takeHoleState reads the taste, the steering and the week's plays, and marks
// the given steps as used.
func (e *Engine) takeHoleState(ctx context.Context, steps []HoleStep) (*holeState, error) {
	now := e.now()
	profile, _, err := e.profileAt(ctx, now)
	if err != nil {
		return nil, err
	}
	lastPlayed, err := e.lastPlayed(ctx, now)
	if err != nil {
		return nil, err
	}
	steering, err := e.Steering(ctx)
	if err != nil {
		return nil, err
	}
	state := &holeState{
		profile: profile, steering: steering, lastPlayed: lastPlayed,
		usedArtists: map[string]bool{}, usedTracks: map[string]bool{},
	}
	for _, step := range steps {
		state.absorb(step)
	}
	return state, nil
}

// absorb marks a step's artist and songs as used.
func (state *holeState) absorb(step HoleStep) {
	state.usedArtists[step.Artist.ID] = true
	for _, track := range step.Tracks {
		state.usedTracks[track.VideoID] = true
	}
}

// eligibleTracks picks the first songs of a page the user can be offered:
// not disliked, hidden or blocked, not played in the last week and not yet in
// the chain.
func (state *holeState) eligibleTracks(topSongs []music.Track) []music.Track {
	tracks := make([]music.Track, 0, holeTracksPerStep)
	for _, track := range topSongs {
		if len(tracks) == holeTracksPerStep {
			break
		}
		if state.offers(track) {
			tracks = append(tracks, track)
		}
	}
	return tracks
}

// offers reports whether a song may go into the chain.
func (state *holeState) offers(track music.Track) bool {
	if track.VideoID == "" || state.usedTracks[track.VideoID] || state.profile.excludes(track) {
		return false
	}
	_, playedThisWeek := state.lastPlayed[track.VideoID]
	return !playedThisWeek
}

// rankRelatedArtists orders the related artists of a page, best first,
// leaving out those already in the chain and blocked ones.
func (state *holeState) rankRelatedArtists(page music.ArtistPage) []music.Item {
	related := []music.Item{}
	seen := map[string]bool{}
	for _, artist := range relatedArtists(page) {
		if seen[artist.ID] || state.usedArtists[artist.ID] || state.profile.BlockedArtists[artist.ID] {
			continue
		}
		seen[artist.ID] = true
		related = append(related, artist)
	}
	scores := map[string]float64{}
	for position, artist := range related {
		scores[artist.ID] = state.relatedScore(artist, position)
	}
	sort.SliceStable(related, func(left, right int) bool {
		return scores[related[left].ID] > scores[related[right].ID]
	})
	return slices.Clone(related)
}

// relatedScore prefers artists the profile does not know, more so the more the
// steering asks for new music, and keeps YouTube's own order among equals.
func (state *holeState) relatedScore(artist music.Item, position int) float64 {
	weight := holeNoveltyBase + holeNoveltySteer*state.steering.Novelty
	alignment := artistNoveltyAlignment(artist.ID, state.profile)
	return weight*alignment - holePositionPenalty*float64(position)
}

// artistNoveltyAlignment is +1 for an artist the profile does not know, minus
// the affinity (up to -1) for a loved one and 0 for a known, not loved one.
func artistNoveltyAlignment(artistID string, profile *Profile) float64 {
	affinity, known := profile.Artists[artistID]
	if !known {
		return 1
	}
	if affinity > 0 {
		return -math.Min(1, affinity)
	}
	return 0
}
