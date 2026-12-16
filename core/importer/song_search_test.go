package importer

import (
	"context"
	"slices"
	"sync"
	"testing"

	"github.com/letsmoe/drift/core/music"
	"github.com/letsmoe/drift/core/spotify"
)

// scriptedCatalog answers only the exact queries it was given, case and
// accents included, the way YouTube Music's picky search behaves.
type scriptedCatalog struct {
	songs   map[string][]music.Track
	results map[string]music.SearchResults

	mutex   sync.Mutex
	queries []string
}

func (catalog *scriptedCatalog) SearchSongs(_ context.Context, query string) ([]music.Track, error) {
	catalog.record("songs: " + query)
	return catalog.songs[query], nil
}

func (catalog *scriptedCatalog) Search(_ context.Context, query string) (music.SearchResults, error) {
	catalog.record("search: " + query)
	return catalog.results[query], nil
}

func (catalog *scriptedCatalog) record(query string) {
	catalog.mutex.Lock()
	defer catalog.mutex.Unlock()
	catalog.queries = append(catalog.queries, query)
}

func wantedSong(title string, artists ...string) spotify.Track {
	return spotify.Track{Title: title, Artists: artists}
}

func videoItem(title, subtitle string, artists ...string) music.Item {
	track := song(title, artists...)
	track.VideoID = "video-" + title
	return music.Item{Kind: music.ItemKindSong, ID: track.VideoID, Title: title, Subtitle: subtitle, Track: &track}
}

func TestFindSongKeepsAmpersandAndCase(t *testing.T) {
	found := song("Milk & Honey", "Hollow Coves")
	found.VideoID = "milk-honey"
	catalog := &scriptedCatalog{songs: map[string][]music.Track{"Milk & Honey Hollow Coves": {found}}}

	result, err := findSong(context.Background(), catalog, wantedSong("Milk & Honey", "Hollow Coves"))
	if err != nil || result.targetID != "milk-honey" {
		t.Fatalf("result = %+v, err = %v, queries = %v", result, err, catalog.queries)
	}
	if len(catalog.queries) != 1 {
		t.Errorf("queries = %v, want only the first", catalog.queries)
	}
}

func TestFindSongKeepsTheVersionOfARemix(t *testing.T) {
	remix := song("Passenger (Mike Shinoda Remix)", "Deftones", "Mike Shinoda")
	remix.VideoID = "remix"
	catalog := &scriptedCatalog{songs: map[string][]music.Track{"Passenger Mike Shinoda Remix Deftones": {remix}}}

	result, err := findSong(context.Background(), catalog, wantedSong("Passenger - Mike Shinoda Remix", "Deftones", "Mike Shinoda"))
	if err != nil || result.targetID != "remix" {
		t.Fatalf("result = %+v, err = %v, queries = %v", result, err, catalog.queries)
	}
}

func TestFindSongFoldsAccentsWhenTheFirstSearchFindsNothing(t *testing.T) {
	found := song("Fire in the Rain", "Måns Zelmerlöw")
	found.VideoID = "fire"
	catalog := &scriptedCatalog{songs: map[string][]music.Track{"Fire in the Rain Mans Zelmerlow": {found}}}

	result, err := findSong(context.Background(), catalog, wantedSong("Fire in the Rain", "Måns Zelmerlöw"))
	if err != nil || result.targetID != "fire" {
		t.Fatalf("result = %+v, err = %v, queries = %v", result, err, catalog.queries)
	}
	want := []string{"songs: Fire in the Rain Måns Zelmerlöw", "songs: Fire in the Rain Mans Zelmerlow"}
	if !slices.Equal(catalog.queries, want) {
		t.Errorf("queries = %v, want %v", catalog.queries, want)
	}
}

func TestFindSongTriesTheArtistFirst(t *testing.T) {
	found := song("Rare Song", "Some Band")
	found.VideoID = "rare"
	catalog := &scriptedCatalog{songs: map[string][]music.Track{"Some Band Rare Song": {found}}}

	result, err := findSong(context.Background(), catalog, wantedSong("Rare Song", "Some Band"))
	if err != nil || result.targetID != "rare" {
		t.Fatalf("result = %+v, err = %v, queries = %v", result, err, catalog.queries)
	}
	want := []string{"songs: Rare Song Some Band", "songs: Some Band Rare Song"}
	if !slices.Equal(catalog.queries, want) {
		t.Errorf("queries = %v, want %v (no accent attempt without accents)", catalog.queries, want)
	}
}

func TestFindSongFallsBackToAVideo(t *testing.T) {
	video := videoItem("Gold", "Wake Owl • 316K plays")
	video.Track.Artists = []music.Artist{}
	catalog := &scriptedCatalog{results: map[string]music.SearchResults{
		"Gold Wake Owl": {Shelves: []music.Shelf{{Title: "Videos", Items: []music.Item{video}}}},
	}}

	result, err := findSong(context.Background(), catalog, wantedSong("Gold", "Wake Owl"))
	if err != nil || result.targetID != "video-Gold" {
		t.Fatalf("result = %+v, err = %v, queries = %v", result, err, catalog.queries)
	}
	if result.track == nil || len(result.track.Artists) != 1 || result.track.Artists[0].Name != "Wake Owl" {
		t.Errorf("track = %+v, want the artist read from the subtitle", result.track)
	}
}

func TestFindSongIgnoresOtherKindsAndWrongSongsInTheUnfilteredSearch(t *testing.T) {
	other := videoItem("Gold Digger", "Kanye West • 1M plays", "Kanye West")
	album := music.Item{Kind: music.ItemKindAlbum, ID: "MPREb_gold", Title: "Gold", Subtitle: "Album • Wake Owl • 2013"}
	catalog := &scriptedCatalog{results: map[string]music.SearchResults{
		"Gold Wake Owl": {Shelves: []music.Shelf{{Title: "Top result", Items: []music.Item{album, other}}}},
	}}

	result, err := findSong(context.Background(), catalog, wantedSong("Gold", "Wake Owl"))
	if err != nil || result.targetID != "" {
		t.Fatalf("result = %+v, err = %v", result, err)
	}
	if len(catalog.queries) != 3 {
		t.Errorf("a miss made %d calls, want 3: %v", len(catalog.queries), catalog.queries)
	}
}

func TestReadableTitle(t *testing.T) {
	cases := map[string]string{
		"Milk & Honey":                    "Milk & Honey",
		"Passenger - Mike Shinoda Remix":  "Passenger Mike Shinoda Remix",
		"Like You Mean It (feat. Rhys)":   "Like You Mean It",
		"Verlier Dich [with Someone]":     "Verlier Dich",
		"Song - Remastered 2011":          "Song",
		"Song (Deluxe Edition)":           "Song",
		"Song (Live)":                     "Song (Live)",
		"Song - Live Version":             "Song Live Version",
		"Song feat. Someone":              "Song",
		"Song - feat. Someone":            "Song",
		"Fire in the Rain":                "Fire in the Rain",
		"(feat. Only a Credit)":           "(feat. Only a Credit)",
		"Song (Radio Edit) (feat. Other)": "Song",
	}
	for title, want := range cases {
		if got := readableTitle(title); got != want {
			t.Errorf("readableTitle(%q) = %q, want %q", title, got, want)
		}
	}
}

func TestFoldAccentsKeepsCaseAndPunctuation(t *testing.T) {
	if got, want := foldAccents("Måns Zelmerlöw & Östen - Ça va?"), "Mans Zelmerlow & Osten - Ca va?"; got != want {
		t.Errorf("foldAccents = %q, want %q", got, want)
	}
}
