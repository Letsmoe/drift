package library

import (
	"errors"
	"fmt"
	"strings"
)

// SmartMatch says whether a track must meet every condition or just one.
type SmartMatch string

// Match modes.
const (
	SmartMatchAll SmartMatch = "all"
	SmartMatchAny SmartMatch = "any"
)

// SmartSort is the order of a smart playlist.
type SmartSort string

// Sorts. Random is stable for one day, so the playlist does not reshuffle
// every time it is opened.
const (
	SmartSortMostPlayed     SmartSort = "mostPlayed"
	SmartSortRecentlyPlayed SmartSort = "recentlyPlayed"
	SmartSortRecentlyLiked  SmartSort = "recentlyLiked"
	SmartSortRandom         SmartSort = "random"
	SmartSortTitle          SmartSort = "title"
)

// SmartConditionKind is what a condition tests.
type SmartConditionKind string

// Condition kinds and the fields of SmartCondition each one reads.
const (
	// SmartLiked needs nothing: the track is liked.
	SmartLiked SmartConditionKind = "liked"
	// SmartNotPlayedForDays needs Days: no play in that many days (never played counts).
	SmartNotPlayedForDays SmartConditionKind = "notPlayedForDays"
	// SmartPlayedAtLeast needs Count and Days: at least Count plays within the last Days days, or ever when Days is 0.
	SmartPlayedAtLeast SmartConditionKind = "playedAtLeast"
	// SmartPlayedInLastDays needs Days: at least one play in that many days.
	SmartPlayedInLastDays SmartConditionKind = "playedInLastDays"
	// SmartAddedInLastDays needs Days: liked or put in a playlist in that many days.
	SmartAddedInLastDays SmartConditionKind = "addedInLastDays"
	// SmartArtistIs needs Target: one of the track's artists is the target.
	SmartArtistIs SmartConditionKind = "artistIs"
	// SmartArtistIsNot needs Target: none of the track's artists is the target.
	SmartArtistIsNot SmartConditionKind = "artistIsNot"
	// SmartArtistPlayedUnder needs Count and Days: the track's first artist has fewer than Count
	// plays within the last Days days, or ever when Days is 0.
	SmartArtistPlayedUnder SmartConditionKind = "artistPlayedUnder"
	// SmartAlbumIs needs Target: the track is on that album.
	SmartAlbumIs SmartConditionKind = "albumIs"
	// SmartDurationUnder needs Seconds: the track is shorter.
	SmartDurationUnder SmartConditionKind = "durationUnder"
	// SmartDurationOver needs Seconds: the track is longer.
	SmartDurationOver SmartConditionKind = "durationOver"
	// SmartInPlaylist needs Target with the local playlist's ID: the track is in it.
	SmartInPlaylist SmartConditionKind = "inPlaylist"
	// SmartNotInPlaylist needs Target with the local playlist's ID: the track is not in it.
	SmartNotInPlaylist SmartConditionKind = "notInPlaylist"
)

const (
	// DefaultSmartLimit is the length of a smart playlist whose rules set none.
	DefaultSmartLimit = 100
	// MaximumSmartLimit is the longest a smart playlist can be.
	MaximumSmartLimit = 500
)

// SmartTarget names the artist, album or playlist a condition is about. An
// artist or album is matched by ID, or by name when YouTube gave none.
type SmartTarget struct {
	ID   string `json:"id"`
	Name string `json:"name"`
}

// SmartCondition is one test a track has to pass.
type SmartCondition struct {
	Kind    SmartConditionKind `json:"kind"`
	Days    int                `json:"days"`
	Count   int                `json:"count"`
	Seconds int                `json:"seconds"`
	Target  *SmartTarget       `json:"target,omitempty"`
}

// SmartRules define the tracks of a smart playlist.
type SmartRules struct {
	Match      SmartMatch       `json:"match"`
	Conditions []SmartCondition `json:"conditions"`
	Sort       SmartSort        `json:"sort"`
	// Limit is the most tracks the playlist holds, 1 to MaximumSmartLimit; 0 means DefaultSmartLimit.
	Limit int `json:"limit"`
}

// ErrInvalidSmartRules is returned (wrapped) for rules that cannot be evaluated.
var ErrInvalidSmartRules = errors.New("library: invalid smart playlist rules")

// normalized fills in defaults and checks every field, so what is stored and
// evaluated is always complete.
func (rules SmartRules) normalized() (SmartRules, error) {
	if rules.Match == "" {
		rules.Match = SmartMatchAll
	}
	if rules.Sort == "" {
		rules.Sort = SmartSortMostPlayed
	}
	if rules.Limit == 0 {
		rules.Limit = DefaultSmartLimit
	}
	if rules.Conditions == nil {
		rules.Conditions = []SmartCondition{}
	}
	err := rules.validate()
	if err != nil {
		return SmartRules{}, err
	}
	return rules, nil
}

func (rules SmartRules) validate() error {
	if rules.Match != SmartMatchAll && rules.Match != SmartMatchAny {
		return fmt.Errorf("%w: match %q", ErrInvalidSmartRules, rules.Match)
	}
	if !isKnownSort(rules.Sort) {
		return fmt.Errorf("%w: sort %q", ErrInvalidSmartRules, rules.Sort)
	}
	if rules.Limit < 1 || rules.Limit > MaximumSmartLimit {
		return fmt.Errorf("%w: limit %d is not between 1 and %d", ErrInvalidSmartRules, rules.Limit, MaximumSmartLimit)
	}
	for position, condition := range rules.Conditions {
		err := condition.validate()
		if err != nil {
			return fmt.Errorf("%w: condition %d: %w", ErrInvalidSmartRules, position+1, err)
		}
	}
	return nil
}

func isKnownSort(sort SmartSort) bool {
	switch sort {
	case SmartSortMostPlayed, SmartSortRecentlyPlayed, SmartSortRecentlyLiked, SmartSortRandom, SmartSortTitle:
		return true
	default:
		return false
	}
}

func (condition SmartCondition) validate() error {
	switch condition.Kind {
	case SmartLiked:
		return nil
	case SmartNotPlayedForDays, SmartPlayedInLastDays, SmartAddedInLastDays:
		return requirePositive("days", condition.Days)
	case SmartPlayedAtLeast, SmartArtistPlayedUnder:
		return condition.validateCountWithinDays()
	case SmartDurationUnder, SmartDurationOver:
		return requirePositive("seconds", condition.Seconds)
	case SmartArtistIs, SmartArtistIsNot, SmartAlbumIs:
		return condition.validateNamedTarget()
	case SmartInPlaylist, SmartNotInPlaylist:
		return condition.validatePlaylistTarget()
	default:
		return fmt.Errorf("unknown kind %q", condition.Kind)
	}
}

func (condition SmartCondition) validateCountWithinDays() error {
	err := requirePositive("count", condition.Count)
	if err != nil {
		return err
	}
	if condition.Days < 0 {
		return errors.New("days cannot be negative")
	}
	return nil
}

func (condition SmartCondition) validateNamedTarget() error {
	if condition.Target == nil || (condition.Target.ID == "" && strings.TrimSpace(condition.Target.Name) == "") {
		return fmt.Errorf("%s needs a target", condition.Kind)
	}
	return nil
}

func (condition SmartCondition) validatePlaylistTarget() error {
	if condition.Target == nil || condition.Target.ID == "" {
		return fmt.Errorf("%s needs the playlist's ID", condition.Kind)
	}
	return nil
}

func requirePositive(field string, value int) error {
	if value < 1 {
		return fmt.Errorf("%s must be at least 1", field)
	}
	return nil
}
