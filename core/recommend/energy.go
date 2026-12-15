package recommend

import (
	"context"
	"math"
	"strings"
	"unicode"

	"github.com/letsmoe/drift/core/music"
)

// There is no audio-feature data (tempo, loudness) without an account or a
// third party, so a track's energy is read from the words in its title and
// album name. Most tracks carry no cue and count as neutral; the steering
// mostly reorders the ones that do, and the mood searches bring more of them in.

// calmWords and energeticWords are matched against whole lower-case words of a
// title or album name. "lo-fi" is folded to "lofi" first.
var (
	calmWords = wordSet(
		"acoustic", "piano", "lofi", "chill", "chillout", "ambient", "sleep", "sleeping", "relax", "relaxing",
		"calm", "calming", "soft", "gentle", "lullaby", "unplugged", "slowed", "mellow", "meditation",
		"quiet", "stripped", "ballad", "serenade", "peaceful", "cozy", "study", "rain", "nocturne",
	)
	energeticWords = wordSet(
		"remix", "club", "dance", "edm", "workout", "hype", "party", "banger", "pump", "energy", "energetic",
		"gym", "rave", "hardstyle", "drill", "sped", "nightcore", "bounce", "anthem", "dubstep", "techno",
		"upbeat", "festival", "punk", "metal", "turbo", "run", "running", "cardio", "bass",
	)
)

// wordSet builds a lookup of the words.
func wordSet(words ...string) map[string]bool {
	set := make(map[string]bool, len(words))
	for _, word := range words {
		set[word] = true
	}
	return set
}

// energyOf rates how calm (-1) or energetic (+1) a track looks from the words
// of its title and album: each energetic cue counts +1, each calm cue -1, the
// sum clamped. A track with no cue is 0.
func energyOf(track music.Track) float64 {
	text := track.Title
	if track.Album != nil {
		text += " " + track.Album.Name
	}
	score := 0
	for _, word := range wordsOf(text) {
		if energeticWords[word] {
			score++
		}
		if calmWords[word] {
			score--
		}
	}
	return clampUnit(float64(score))
}

// wordsOf splits text into lower-case words, with "lo-fi" folded to "lofi".
func wordsOf(text string) []string {
	folded := strings.ReplaceAll(strings.ToLower(text), "lo-fi", "lofi")
	return strings.FieldsFunc(folded, func(character rune) bool {
		return !unicode.IsLetter(character) && !unicode.IsDigit(character)
	})
}

// moodQueries are the song searches that bring tracks of the wanted mood in;
// none when the energy steering is too close to neutral.
func moodQueries(steering Steering) []string {
	if math.Abs(steering.Energy) < moodSourceThreshold {
		return nil
	}
	if steering.Energy < 0 {
		return []string{"calm acoustic songs", "chill relaxing songs"}
	}
	return []string{"energetic upbeat songs", "workout songs"}
}

// moodReason explains a track by the mood the user steered towards.
func moodReason(steering Steering) Reason {
	if steering.Energy < 0 {
		return Reason{Kind: ReasonMood, EntityID: "calm", EntityName: "Calm", Text: "Calm picks for you"}
	}
	return Reason{Kind: ReasonMood, EntityID: "energetic", EntityName: "Energetic", Text: "Energetic picks for you"}
}

// moodCandidates turns the results of the mood searches into candidates, their
// prior scaled by how far the energy steering leans.
func moodCandidates(results [][]music.Track, steering Steering) []candidate {
	prior := moodPrior * math.Abs(steering.Energy)
	candidates := []candidate{}
	for _, tracks := range results {
		tracks = firstTracks(tracks, tracksPerMoodQuery)
		candidates = append(candidates, trackCandidates(tracks, SourceMood, prior, moodReason(steering))...)
	}
	return candidates
}

// fetchMoodCandidates runs the mood searches one after the other (they are
// cached) for autoplay and magic shuffle. A failing search is logged and
// skipped, like any other source.
func (e *Engine) fetchMoodCandidates(ctx context.Context, steering Steering) []candidate {
	queries := moodQueries(steering)
	results := make([][]music.Track, 0, len(queries))
	for _, query := range queries {
		tracks, err := e.catalog.searchSongs(ctx, query)
		if err != nil {
			e.logger.Debug("recommend: mood search failed", "query", query, "error", err)
			continue
		}
		results = append(results, tracks)
	}
	return moodCandidates(results, steering)
}
