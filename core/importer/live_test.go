//go:build live

package importer

import (
	"testing"

	"github.com/letsmoe/drift/core/innertube"
	"github.com/letsmoe/drift/core/music"
	"github.com/letsmoe/drift/core/spotify"
)

// TestLiveFindSong runs songs that the plain "<title> <artist>" search misses
// against the real catalog.
func TestLiveFindSong(t *testing.T) {
	client := innertube.NewClient()
	cases := []struct {
		track          spotify.Track
		expectedArtist string
	}{
		{spotify.Track{Title: "Milk & Honey", Artists: []string{"Hollow Coves"}}, "Hollow Coves"},
		{spotify.Track{Title: "Fire in the Rain", Artists: []string{"Måns Zelmerlöw"}}, "Måns Zelmerlöw"},
		{spotify.Track{Title: "Gold", Artists: []string{"Wake Owl"}}, "Wake Owl"},
		{spotify.Track{Title: "Passenger - Mike Shinoda Remix", Artists: []string{"Deftones", "Mike Shinoda"}}, "Deftones"},
		{spotify.Track{Title: "Like You Mean It", Artists: []string{"Robin Schulz", "Rhys Frank"}}, "Robin Schulz"},
		{spotify.Track{Title: "Verlier Dich", Artists: []string{"Provinz"}}, "Provinz"},
	}
	for _, testCase := range cases {
		t.Run(testCase.track.Title, func(t *testing.T) {
			result, err := findSong(t.Context(), client, testCase.track)
			if err != nil {
				t.Fatalf("find song: %v", err)
			}
			if result.track == nil {
				t.Fatalf("%q by %v was not found", testCase.track.Title, testCase.track.Artists)
			}
			t.Logf("found %q %v (%s), score %.2f", result.track.Title, result.track.Artists, result.targetID, result.score)
			if !creditsArtist(result.track.Artists, testCase.expectedArtist) {
				t.Errorf("artists = %v, want %q among them", result.track.Artists, testCase.expectedArtist)
			}
		})
	}
}

func creditsArtist(artists []music.Artist, name string) bool {
	for _, artist := range artists {
		if foldText(artist.Name) == foldText(name) {
			return true
		}
	}
	return false
}
