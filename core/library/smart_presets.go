package library

import (
	"context"
	"fmt"
)

// SmartPreset is a ready-made smart playlist the user can add in one tap.
type SmartPreset struct {
	ID          string     `json:"id"`
	Name        string     `json:"name"`
	Description string     `json:"description"`
	Rules       SmartRules `json:"rules"`
}

// SmartPresets lists the built-in presets.
func SmartPresets() []SmartPreset {
	return []SmartPreset{
		{
			ID:          "forgotten-favourites",
			Name:        "Forgotten favourites",
			Description: "Songs you like and have not played for a month.",
			Rules: SmartRules{
				Match: SmartMatchAll,
				Conditions: []SmartCondition{
					{Kind: SmartLiked},
					{Kind: SmartNotPlayedForDays, Days: 30},
				},
				Sort:  SmartSortRandom,
				Limit: 100,
			},
		},
		{
			ID:          "on-repeat",
			Name:        "On repeat",
			Description: "Songs you played at least five times in the last two weeks.",
			Rules: SmartRules{
				Match:      SmartMatchAll,
				Conditions: []SmartCondition{{Kind: SmartPlayedAtLeast, Count: 5, Days: 14}},
				Sort:       SmartSortMostPlayed,
				Limit:      50,
			},
		},
		{
			ID:          "fresh-likes",
			Name:        "Fresh likes",
			Description: "Songs you liked in the last two weeks.",
			Rules: SmartRules{
				Match: SmartMatchAll,
				Conditions: []SmartCondition{
					{Kind: SmartLiked},
					{Kind: SmartAddedInLastDays, Days: 14},
				},
				Sort:  SmartSortRecentlyLiked,
				Limit: 100,
			},
		},
		{
			ID:          "deep-cuts",
			Name:        "Deep cuts you love",
			Description: "Liked songs by artists you hardly ever play.",
			Rules: SmartRules{
				Match: SmartMatchAll,
				Conditions: []SmartCondition{
					{Kind: SmartLiked},
					{Kind: SmartArtistPlayedUnder, Count: 10, Days: 90},
				},
				Sort:  SmartSortRandom,
				Limit: 50,
			},
		},
	}
}

// AddSmartPreset creates a smart playlist from the preset with the given ID.
func (library *Library) AddSmartPreset(ctx context.Context, presetID string) (SmartPlaylist, error) {
	for _, preset := range SmartPresets() {
		if preset.ID == presetID {
			return library.CreateSmartPlaylist(ctx, preset.Name, preset.Rules)
		}
	}
	return SmartPlaylist{}, fmt.Errorf("library: smart preset %q: %w", presetID, ErrNotFound)
}
