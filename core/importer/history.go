package importer

import (
	"context"
	"fmt"
	"slices"
	"strings"

	"github.com/letsmoe/drift/core/exports"
	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
)

const (
	// historyContext is the play context of imported listens.
	historyContext = "import"
	// unknownListenSeconds is how long a listen lasted when neither the
	// export nor the matched song says.
	unknownListenSeconds = 180
	// countedListenSeconds is the length from which a listen counts as heard
	// and not skipped, as in the library's own definition of a play.
	countedListenSeconds = 30
	historyPlaylistLabel = "Listening history"
)

func countPlayTracks(plays []exports.Play) int {
	distinct := map[string]bool{}
	for _, play := range plays {
		distinct[play.Track.Key()] = true
	}
	return len(distinct)
}

// mostPlayed keeps the plays of the limit songs listened to most (ties go to
// the one heard last); with no limit it keeps all of them.
func mostPlayed(plays []exports.Play, limit int) []exports.Play {
	if limit <= 0 {
		return plays
	}
	standings := standingsOf(plays)
	if len(standings) <= limit {
		return plays
	}
	slices.SortFunc(standings, compareStandings)
	kept := map[string]bool{}
	for _, standing := range standings[:limit] {
		kept[standing.key] = true
	}
	chosen := make([]exports.Play, 0, len(plays))
	for _, play := range plays {
		if kept[play.Track.Key()] {
			chosen = append(chosen, play)
		}
	}
	return chosen
}

type standing struct {
	key      string
	count    int
	lastPlay int64
}

func standingsOf(plays []exports.Play) []standing {
	positions := map[string]int{}
	standings := []standing{}
	for _, play := range plays {
		key := play.Track.Key()
		position, known := positions[key]
		if !known {
			position = len(standings)
			positions[key] = position
			standings = append(standings, standing{key: key})
		}
		standings[position].count++
		standings[position].lastPlay = max(standings[position].lastPlay, play.PlayedAt.Unix())
	}
	return standings
}

func compareStandings(left, right standing) int {
	if left.count != right.count {
		return right.count - left.count
	}
	if left.lastPlay != right.lastPlay {
		if left.lastPlay > right.lastPlay {
			return -1
		}
		return 1
	}
	return strings.Compare(left.key, right.key)
}

// applyPlays writes the listens of matched songs as plays that keep their
// own times and carry the source's origin, so a re-import adds nothing twice.
func (importer *Importer) applyPlays(ctx context.Context, profile sourceProfile, plays []exports.Play, outcomes map[string]resolved, result *Result) error {
	if len(plays) == 0 {
		return nil
	}
	matchedTracks := map[string]music.Track{}
	counted := map[string]bool{}
	records := make([]library.PlayRecord, 0, len(plays))
	for _, play := range plays {
		key := play.Track.Key()
		outcome := outcomes[key]
		if !counted[key] {
			counted[key] = true
			countPlayedSong(result, play, outcome)
		}
		if !outcome.matched() {
			continue
		}
		matchedTracks[key] = *outcome.track
		records = append(records, listenRecord(play, *outcome.track))
	}
	return importer.writePlays(ctx, profile, matchedTracks, records, result)
}

// countPlayedSong counts a song of the history, once for all its listens.
func countPlayedSong(result *Result, play exports.Play, outcome resolved) {
	if outcome.matched() {
		result.Plays.Matched++
		return
	}
	result.Plays.Unmatched++
	result.Unmatched = append(result.Unmatched, unmatchedTrack(play.Track, historyPlaylistLabel))
}

func listenRecord(play exports.Play, track music.Track) library.PlayRecord {
	seconds := play.Seconds
	if seconds <= 0 {
		seconds = track.DurationSeconds
	}
	if seconds <= 0 {
		seconds = unknownListenSeconds
	}
	// A listen the export measured at a few seconds was a skip.
	heard := play.Seconds <= 0 || play.Seconds >= countedListenSeconds
	return library.PlayRecord{
		VideoID: track.VideoID, Context: historyContext, StartedAt: play.PlayedAt,
		ProgressSeconds: seconds, Completed: heard,
	}
}

func (importer *Importer) writePlays(ctx context.Context, profile sourceProfile, matchedTracks map[string]music.Track, records []library.PlayRecord, result *Result) error {
	result.PlayCount = len(records)
	if len(records) == 0 {
		return nil
	}
	tracks := make([]music.Track, 0, len(matchedTracks))
	for _, track := range matchedTracks {
		tracks = append(tracks, track)
	}
	err := importer.library.SaveTracks(ctx, tracks, music.ItemKindSong)
	if err != nil {
		return fmt.Errorf("importer: %w", err)
	}
	err = importer.library.RestorePlays(ctx, profile.playOrigin, records)
	if err != nil {
		return fmt.Errorf("importer: %w", err)
	}
	return nil
}
