package releases

import (
	"context"
	"fmt"
	"sort"

	"github.com/letsmoe/drift/core/music"
	"github.com/letsmoe/drift/core/recommend"
)

// watchedArtist is an artist whose page is read for new releases.
type watchedArtist struct {
	id   string
	name string
}

// watchedArtists lists the followed artists first, then the artists the taste
// profile loves most, without repeats and without blocked ones.
func (service *Service) watchedArtists(ctx context.Context) ([]watchedArtist, error) {
	profile, err := service.taste.Profile(ctx)
	if err != nil {
		return nil, fmt.Errorf("releases: read taste profile: %w", err)
	}
	saved, err := service.library.SavedItems(ctx)
	if err != nil {
		return nil, fmt.Errorf("releases: read followed artists: %w", err)
	}
	artists := []watchedArtist{}
	listed := map[string]bool{}
	add := func(artist watchedArtist) {
		if artist.id == "" || listed[artist.id] || profile.BlockedArtists[artist.id] {
			return
		}
		listed[artist.id] = true
		artists = append(artists, artist)
	}
	for _, item := range saved {
		if item.Item.Kind == music.ItemKindArtist {
			add(watchedArtist{id: item.Item.ID, name: item.Item.Title})
		}
	}
	for _, artist := range lovedArtists(profile) {
		add(artist)
	}
	return artists, nil
}

// lovedArtists returns the artists whose affinity reaches minimumAffinity,
// strongest first, at most maximumLovedArtists.
func lovedArtists(profile *recommend.Profile) []watchedArtist {
	loved := []watchedArtist{}
	for id, affinity := range profile.Artists {
		if affinity >= minimumAffinity && !profile.BlockedArtists[id] {
			loved = append(loved, watchedArtist{id: id, name: profile.ArtistNames[id]})
		}
	}
	sort.Slice(loved, func(left, right int) bool {
		leftAffinity := profile.Artists[loved[left].id]
		rightAffinity := profile.Artists[loved[right].id]
		if leftAffinity != rightAffinity {
			return leftAffinity > rightAffinity
		}
		return loved[left].id < loved[right].id
	})
	if len(loved) > maximumLovedArtists {
		loved = loved[:maximumLovedArtists]
	}
	return loved
}
