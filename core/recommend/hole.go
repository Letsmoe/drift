package recommend

import (
	"context"
	"errors"
	"fmt"
	"slices"

	"github.com/letsmoe/drift/core/music"
)

var (
	// ErrHoleArtistEmpty is returned when an artist has no song left to play
	// (all disliked, blocked or played in the last week).
	ErrHoleArtistEmpty = errors.New("recommend: the artist has no songs to play")
	// ErrHoleChoice is returned for a step or candidate that does not exist.
	ErrHoleChoice = errors.New("recommend: no such step or candidate")
	// ErrHoleEmpty is returned when a hole without steps is extended.
	ErrHoleEmpty = errors.New("recommend: the hole has no steps")
	// errHoleEnd marks a chain that has no related artist left to go to.
	errHoleEnd = errors.New("recommend: no related artist left")
)

// HoleStep is one stop of a rabbit hole: an artist with a few of their top songs.
type HoleStep struct {
	Artist music.Item    `json:"artist"`
	Tracks []music.Track `json:"tracks"`
	// Candidates are the related artists this step could have been, Artist
	// among them at index Chosen. The seed step offers only itself.
	Candidates []music.Item `json:"candidates"`
	Chosen     int          `json:"chosen"`
}

// Hole is a chain of related artists, started from one artist. It is a plain
// value: the engine keeps no state about it, callers pass it back in.
type Hole struct {
	ID    string     `json:"id"`
	Steps []HoleStep `json:"steps"`
	// Ended is set when the last artist has no unvisited related artist.
	Ended bool `json:"ended"`
}

// TracksFrom returns the songs of every step from step on, in play order.
func (hole Hole) TracksFrom(step int) []music.Track {
	tracks := []music.Track{}
	for index := max(step, 0); index < len(hole.Steps); index++ {
		tracks = append(tracks, hole.Steps[index].Tracks...)
	}
	return tracks
}

// clone copies the step list, so extending the copy leaves the original alone.
func (hole Hole) clone() Hole {
	hole.Steps = slices.Clone(hole.Steps)
	return hole
}

// StartHole starts a hole at an artist (browse ID) and walks the first few steps.
func (e *Engine) StartHole(ctx context.Context, artistID string) (Hole, error) {
	state, err := e.takeHoleState(ctx, nil)
	if err != nil {
		return Hole{}, err
	}
	page, err := e.catalog.artist(ctx, artistID)
	if err != nil {
		return Hole{}, err
	}
	tracks := state.eligibleTracks(page.TopSongs)
	if len(tracks) == 0 {
		return Hole{}, ErrHoleArtistEmpty
	}
	seed := artistItemOf(music.Item{ID: artistID}, page)
	hole := Hole{
		ID:    fmt.Sprintf("%s-%d", artistID, e.now().UnixMilli()),
		Steps: []HoleStep{{Artist: seed, Tracks: tracks, Candidates: []music.Item{seed}}},
	}
	return e.ExtendHole(ctx, hole, holeFirstSteps-1)
}

// ExtendHole adds up to steps steps. It stops early, and marks the hole Ended,
// when no related artist is left. A failing catalog only fails the call when
// not a single step could be added.
func (e *Engine) ExtendHole(ctx context.Context, hole Hole, steps int) (Hole, error) {
	if len(hole.Steps) == 0 {
		return hole, ErrHoleEmpty
	}
	state, err := e.takeHoleState(ctx, hole.Steps)
	if err != nil {
		return hole, err
	}
	extended := hole.clone()
	for added := 0; added < steps; added++ {
		step, err := e.nextHoleStep(ctx, state, extended.Steps[len(extended.Steps)-1])
		if errors.Is(err, errHoleEnd) {
			extended.Ended = true
			return extended, nil
		}
		if err != nil && added == 0 {
			return hole, err
		}
		if err != nil {
			logSourceFailure(e.logger, "hole", err)
			return extended, nil
		}
		extended.Steps = append(extended.Steps, step)
		state.absorb(step)
	}
	return extended, nil
}

// ChooseHoleBranch swaps the artist of a step for another of its candidates
// and rebuilds the steps after it (up to holeRefillLimit steps in all; the
// chain extends lazily from there).
func (e *Engine) ChooseHoleBranch(ctx context.Context, hole Hole, stepIndex, candidateIndex int) (Hole, error) {
	if stepIndex < 1 || stepIndex >= len(hole.Steps) {
		return hole, ErrHoleChoice
	}
	step := hole.Steps[stepIndex]
	if candidateIndex < 0 || candidateIndex >= len(step.Candidates) {
		return hole, ErrHoleChoice
	}
	if candidateIndex == step.Chosen {
		return hole, nil
	}
	branched, err := e.branchHole(ctx, hole, stepIndex, candidateIndex)
	if err != nil {
		return hole, err
	}
	refill := min(len(hole.Steps), holeRefillLimit) - len(branched.Steps)
	if refill <= 0 {
		return branched, nil
	}
	refilled, err := e.ExtendHole(ctx, branched, refill)
	if err != nil {
		logSourceFailure(e.logger, "hole", err)
		return branched, nil
	}
	return refilled, nil
}

// branchHole returns the hole cut at stepIndex, with that step now at the
// chosen candidate.
func (e *Engine) branchHole(ctx context.Context, hole Hole, stepIndex, candidateIndex int) (Hole, error) {
	state, err := e.takeHoleState(ctx, hole.Steps[:stepIndex])
	if err != nil {
		return hole, err
	}
	step := hole.Steps[stepIndex]
	candidate := step.Candidates[candidateIndex]
	page, err := e.catalog.artist(ctx, candidate.ID)
	if err != nil {
		return hole, err
	}
	tracks := state.eligibleTracks(page.TopSongs)
	if len(tracks) == 0 {
		return hole, ErrHoleArtistEmpty
	}
	chosen := HoleStep{
		Artist:     artistItemOf(candidate, page),
		Tracks:     tracks,
		Candidates: slices.Clone(step.Candidates),
		Chosen:     candidateIndex,
	}
	steps := append(slices.Clone(hole.Steps[:stepIndex]), chosen)
	return Hole{ID: hole.ID, Steps: steps}, nil
}

// nextHoleStep walks from the last step to the best related artist that has
// songs to play.
func (e *Engine) nextHoleStep(ctx context.Context, state *holeState, last HoleStep) (HoleStep, error) {
	page, err := e.catalog.artist(ctx, last.Artist.ID)
	if err != nil {
		return HoleStep{}, err
	}
	pool := state.rankRelatedArtists(page)
	var lastFailure error
	for index, candidate := range pool[:min(holeProbeLimit, len(pool))] {
		candidatePage, err := e.catalog.artist(ctx, candidate.ID)
		if err != nil {
			lastFailure = err
			continue
		}
		tracks := state.eligibleTracks(candidatePage.TopSongs)
		if len(tracks) == 0 {
			continue
		}
		return HoleStep{
			Artist:     artistItemOf(candidate, candidatePage),
			Tracks:     tracks,
			Candidates: offeredCandidates(artistItemOf(candidate, candidatePage), pool[index+1:]),
		}, nil
	}
	if lastFailure != nil {
		return HoleStep{}, lastFailure
	}
	return HoleStep{}, errHoleEnd
}

// offeredCandidates lists the chosen artist first, then the best of the rest.
func offeredCandidates(chosen music.Item, rest []music.Item) []music.Item {
	offered := []music.Item{chosen}
	return append(offered, rest[:min(holeCandidatesPerStep-1, len(rest))]...)
}

// artistItemOf fills what a shelf item lacks (name, photo) from the artist's page.
func artistItemOf(item music.Item, page music.ArtistPage) music.Item {
	item.Kind = music.ItemKindArtist
	if item.ID == "" {
		item.ID = page.ID
	}
	if item.Title == "" {
		item.Title = page.Name
	}
	if len(item.Thumbnails) == 0 {
		item.Thumbnails = page.Thumbnails
	}
	return item
}
