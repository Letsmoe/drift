package recommend

import (
	"context"
	"encoding/json"
	"fmt"
	"math"

	"github.com/letsmoe/drift/core/music"
)

// steeringSettingKey is where the library keeps the steering.
const steeringSettingKey = "recommendation.steering"

// Steering is how the user bends recommendations and autoplay. Both numbers
// are in [-1, 1] and 0 is neutral: with the zero value the engine ranks
// exactly as it did before steering existed.
type Steering struct {
	// Novelty goes from -1 (familiar: known artists and loved tracks) to +1
	// (new: unknown artists, more exploration).
	Novelty float64 `json:"novelty"`
	// Energy goes from -1 (calm) to +1 (energetic). It is judged from title
	// keywords, see energyOf.
	Energy float64 `json:"energy"`
}

// clamped returns the steering with both numbers inside [-1, 1]; NaN becomes 0.
func (steering Steering) clamped() Steering {
	return Steering{Novelty: clampUnit(steering.Novelty), Energy: clampUnit(steering.Energy)}
}

// clampUnit limits value to [-1, 1] and turns NaN into 0.
func clampUnit(value float64) float64 {
	if math.IsNaN(value) {
		return 0
	}
	return math.Max(-1, math.Min(1, value))
}

// Steering returns the stored steering, neutral when none was set.
func (e *Engine) Steering(ctx context.Context) (Steering, error) {
	stored, found, err := e.library.Setting(ctx, steeringSettingKey)
	if err != nil || !found {
		return Steering{}, err
	}
	var steering Steering
	err = json.Unmarshal([]byte(stored), &steering)
	if err != nil {
		return Steering{}, fmt.Errorf("recommend: decode steering: %w", err)
	}
	return steering.clamped(), nil
}

// SetSteering stores the steering and drops the memoized feed, so the next
// Feed or Rows call ranks again with it.
func (e *Engine) SetSteering(ctx context.Context, steering Steering) error {
	encoded, err := json.Marshal(steering.clamped())
	if err != nil {
		return fmt.Errorf("recommend: encode steering: %w", err)
	}
	err = e.library.SetSetting(ctx, steeringSettingKey, string(encoded))
	if err != nil {
		return err
	}
	e.mutex.Lock()
	defer e.mutex.Unlock()
	e.cache = nil
	e.discover = nil
	return nil
}

// sourcePriorFactor scales a source's prior: known-artist sources shrink and
// exploration grows as novelty rises, and the other way round. Deep cuts only
// grow on the novelty side.
func (steering Steering) sourcePriorFactor(source string) float64 {
	switch source {
	case SourceArtist, SourceRediscover:
		return 1 - steerFamiliarSourceShift*steering.Novelty
	case SourceExplore:
		return 1 + steerExploreSourceShift*steering.Novelty
	case SourceDeepCuts:
		return 1 + steerDeepCutSourceShift*math.Max(0, steering.Novelty)
	}
	return 1
}

// topArtistBudget is how many top artists' pages are fetched: more when the
// user wants familiar music.
func (steering Steering) topArtistBudget() int {
	return topArtistLimit + int(math.Round(steerExtraTopArtists*math.Max(0, -steering.Novelty)))
}

// exploreArtistBudget is how many unknown related artists are explored: more
// when the user wants new music.
func (steering Steering) exploreArtistBudget() int {
	return exploreArtistLimit + int(math.Round(steerExtraExploreArtists*math.Max(0, steering.Novelty)))
}

// explorationInterval is how many slots pass between reserved exploration
// slots: every 3rd at full novelty, every 7th when neutral, every 14th at
// full familiarity.
func (steering Steering) explorationInterval() int {
	if steering.Novelty >= 0 {
		return int(math.Round(explorationEvery - (explorationEvery-explorationEveryNewest)*steering.Novelty))
	}
	return int(math.Round(explorationEvery - (explorationEveryFamiliar-explorationEvery)*steering.Novelty))
}

// noveltyAlignment says how new a track is to the profile, from -1 (matches a
// loved artist or album) to +1 (neither artist nor album is known). Artists the
// profile knows without liking them count as neither.
func noveltyAlignment(track music.Track, profile *Profile) float64 {
	match := affinityMatch(track, profile)
	if match > 0 {
		return -math.Min(1, match)
	}
	if isKnownToProfile(track, profile) {
		return 0
	}
	return 1
}

// isKnownToProfile reports whether any artist or the album of the track has an
// affinity in the profile.
func isKnownToProfile(track music.Track, profile *Profile) bool {
	for _, artistID := range artistIDsOf(track) {
		_, known := profile.Artists[artistID]
		if known {
			return true
		}
	}
	_, known := profile.Albums[albumID(track)]
	return known
}

// steeringScore is what steering adds to a candidate's score.
func steeringScore(track music.Track, profile *Profile, steering Steering) float64 {
	novelty := steerNoveltyWeight * steering.Novelty * noveltyAlignment(track, profile)
	energy := steerEnergyWeight * steering.Energy * energyOf(track)
	return novelty + energy
}
