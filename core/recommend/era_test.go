package recommend

import (
	"errors"
	"fmt"
	"slices"
	"testing"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
)

// albumCard is an album shelf item as an artist page lists it.
func albumCard(albumIdentifier, subtitle string) music.Item {
	return music.Item{Kind: music.ItemKindAlbum, ID: albumIdentifier, Title: "Album " + albumIdentifier, Subtitle: subtitle}
}

// addAlbumPage registers an album page of the year with the given tracks.
func addAlbumPage(catalog *fakeCatalog, albumIdentifier, year string, tracks ...music.Track) {
	catalog.albums[albumIdentifier] = music.AlbumPage{ID: albumIdentifier, Title: "Album " + albumIdentifier, Year: year, Tracks: tracks}
}

// addEraArtist registers an artist page with top songs, albums and related artists.
func addEraArtist(catalog *fakeCatalog, artistID string, topSongs []music.Track, albums []music.Item, related ...string) {
	shelves := []music.Shelf{{Title: "Albums", Items: albums}}
	relatedItems := []music.Item{}
	for _, relatedID := range related {
		relatedItems = append(relatedItems, music.Item{Kind: music.ItemKindArtist, ID: relatedID, Title: "Name " + relatedID})
	}
	if len(relatedItems) > 0 {
		shelves = append(shelves, music.Shelf{Title: "Fans might also like", Items: relatedItems})
	}
	catalog.artists[artistID] = music.ArtistPage{ID: artistID, Name: "Name " + artistID, TopSongs: topSongs, Shelves: shelves}
}

// eightiesWorld builds a catalog where artist "s" released in the 70s, 80s and
// 90s, a related artist "r" in the 80s, and the radio of "s-hit" mixes decades.
func eightiesWorld(catalog *fakeCatalog) {
	hit := makeTrack("s-hit", "s", "s80")
	addEraArtist(catalog, "s",
		[]music.Track{hit, makeTrack("s-late", "s", "s90")},
		[]music.Item{albumCard("s80", "1985"), albumCard("s90", "1994"), albumCard("s70", "Single • 1975")}, "r")
	addEraArtist(catalog, "r",
		[]music.Track{makeTrack("r-hit", "r", "r80")},
		[]music.Item{albumCard("r80", "1983")})
	addAlbumPage(catalog, "s80", "1985",
		makeTrack("s80-1", "s", "s80"), makeTrack("s80-2", "s", "s80"), makeTrack("s80-3", "s", "s80"), makeTrack("s80-4", "s", "s80"))
	addAlbumPage(catalog, "r80", "1983", makeTrack("r80-1", "r", "r80"), makeTrack("r80-2", "r", "r80"))
	catalog.radios["s-hit"] = []music.Track{
		makeTrack("x-old", "x", "x80"), makeTrack("x-new", "y", "x00"), makeTrack("x-bare", "z", ""),
	}
	addAlbumPage(catalog, "x80", "1981")
	addAlbumPage(catalog, "x00", "2003")
}

func eightiesRadio() EraRadio {
	return EraRadio{Seed: EraSeed{Kind: EraSeedArtist, ID: "s", Name: "Name s"}, Decade: 1980}
}

func videoIDsOf(tracks []music.Track) []string {
	ids := []string{}
	for _, track := range tracks {
		ids = append(ids, track.VideoID)
	}
	return ids
}

func TestEraDecadesListTheArtistsReleaseDecades(t *testing.T) {
	environment := newTestEnvironment(t)
	eightiesWorld(environment.catalog)

	decades, err := environment.engine.EraDecades(t.Context(), "s")
	if err != nil {
		t.Fatal(err)
	}

	if !slices.Equal(decades, []int{1970, 1980, 1990}) {
		t.Errorf("decades = %v, want [1970 1980 1990]", decades)
	}
}

func TestEraRadioOfAnArtistKeepsToTheDecade(t *testing.T) {
	environment := newTestEnvironment(t)
	eightiesWorld(environment.catalog)

	tracks, err := environment.engine.EraTracks(t.Context(), EraRequest{Radio: eightiesRadio()})
	if err != nil {
		t.Fatal(err)
	}

	ids := videoIDsOf(tracks)
	for _, wanted := range []string{"s-hit", "r-hit", "x-old"} {
		if !slices.Contains(ids, wanted) {
			t.Errorf("%s of the 80s is missing from %v", wanted, ids)
		}
	}
	for _, unwanted := range []string{"s-late", "x-new", "x-bare"} {
		if slices.Contains(ids, unwanted) {
			t.Errorf("%s is not from the 80s but was returned: %v", unwanted, ids)
		}
	}
}

func TestEraRadioCapsSongsPerAlbum(t *testing.T) {
	environment := newTestEnvironment(t)
	eightiesWorld(environment.catalog)

	tracks, err := environment.engine.EraTracks(t.Context(), EraRequest{Radio: eightiesRadio()})
	if err != nil {
		t.Fatal(err)
	}

	onAlbum := 0
	for _, track := range tracks {
		if track.Album != nil && track.Album.ID == "s80" {
			onAlbum++
		}
	}
	if onAlbum > eraAlbumPerCall {
		t.Errorf("%d songs of one album, want at most %d", onAlbum, eraAlbumPerCall)
	}
}

func TestEraRadioLeavesOutDislikedHiddenAndExcludedSongs(t *testing.T) {
	environment := newTestEnvironment(t)
	eightiesWorld(environment.catalog)
	ctx := t.Context()
	environment.dislike(t, makeTrack("s80-1", "s", "s80"), 0)
	err := environment.library.BlockRecommendation(ctx, library.BlockTrack, "s80-2", "Title s80-2")
	if err != nil {
		t.Fatal(err)
	}
	err = environment.library.BlockRecommendation(ctx, library.BlockArtist, "r", "Name r")
	if err != nil {
		t.Fatal(err)
	}

	tracks, err := environment.engine.EraTracks(ctx, EraRequest{Radio: eightiesRadio(), Exclude: map[string]bool{"s80-3": true}})
	if err != nil {
		t.Fatal(err)
	}

	for _, track := range tracks {
		switch track.VideoID {
		case "s80-1", "s80-2", "s80-3", "r-hit", "r80-1", "r80-2":
			t.Errorf("%s was disliked, hidden, blocked or excluded but returned", track.VideoID)
		}
	}
}

func TestEraRadioReadsTheAnchorsRadioWhenExtending(t *testing.T) {
	environment := newTestEnvironment(t)
	eightiesWorld(environment.catalog)
	environment.catalog.radios["played"] = []music.Track{makeTrack("from-anchor", "q", "q80")}
	addAlbumPage(environment.catalog, "q80", "1989")
	anchor := makeTrack("played", "s", "s80")

	tracks, err := environment.engine.EraTracks(t.Context(), EraRequest{Radio: eightiesRadio(), Anchor: &anchor})
	if err != nil {
		t.Fatal(err)
	}

	if !slices.Contains(videoIDsOf(tracks), "from-anchor") {
		t.Errorf("the anchor's radio was not used: %v", videoIDsOf(tracks))
	}
}

func TestGenreEraRadioSearchesAndChecksYears(t *testing.T) {
	environment := newTestEnvironment(t)
	environment.catalog.searches["1980s rock"] = []music.Track{
		makeTrack("g-old", "a", "g80"), makeTrack("g-new", "b", "g10"),
	}
	environment.catalog.searches["best rock songs of the 1980s"] = []music.Track{makeTrack("g-old2", "c", "g80b")}
	addAlbumPage(environment.catalog, "g80", "1984")
	addAlbumPage(environment.catalog, "g80b", "1987")
	addAlbumPage(environment.catalog, "g10", "2012")
	radio := EraRadio{Seed: EraSeed{Kind: EraSeedGenre, Name: "rock"}, Decade: 1980}

	tracks, err := environment.engine.EraTracks(t.Context(), EraRequest{Radio: radio})
	if err != nil {
		t.Fatal(err)
	}

	ids := videoIDsOf(tracks)
	slices.Sort(ids)
	if !slices.Equal(ids, []string{"g-old", "g-old2"}) {
		t.Errorf("tracks = %v, want the two 80s songs", ids)
	}
	if environment.catalog.callCount("artist") != 0 {
		t.Error("a genre radio has no artist page to read")
	}
}

func TestEraRadioBoundsAndCachesCatalogCalls(t *testing.T) {
	environment := newTestEnvironment(t)
	eightiesWorld(environment.catalog)
	radio := []music.Track{}
	for index := range 60 {
		albumIdentifier := fmt.Sprintf("bulk%d", index)
		radio = append(radio, makeTrack(fmt.Sprintf("bulk-%d", index), fmt.Sprintf("artist%d", index), albumIdentifier))
		addAlbumPage(environment.catalog, albumIdentifier, "1986")
	}
	environment.catalog.radios["s-hit"] = radio

	_, err := environment.engine.EraTracks(t.Context(), EraRequest{Radio: eightiesRadio()})
	if err != nil {
		t.Fatal(err)
	}
	firstCalls := environment.catalog.callCount("album")
	_, err = environment.engine.EraTracks(t.Context(), EraRequest{Radio: eightiesRadio()})
	if err != nil {
		t.Fatal(err)
	}

	if firstCalls > eraMinedAlbums+eraLookupAlbums {
		t.Errorf("%d album pages read, want at most %d", firstCalls, eraMinedAlbums+eraLookupAlbums)
	}
	if environment.catalog.callCount("album") != firstCalls {
		t.Error("the second call read albums again instead of the cache")
	}
}

func TestEraRadioWithoutSongsOfTheDecadeIsEmpty(t *testing.T) {
	environment := newTestEnvironment(t)
	eightiesWorld(environment.catalog)
	radio := EraRadio{Seed: EraSeed{Kind: EraSeedArtist, ID: "s", Name: "Name s"}, Decade: 1960}

	_, err := environment.engine.EraTracks(t.Context(), EraRequest{Radio: radio})

	if !errors.Is(err, ErrEraEmpty) {
		t.Errorf("err = %v, want ErrEraEmpty", err)
	}
}

func TestEraRadioReportsAnOfflineCatalog(t *testing.T) {
	environment := newTestEnvironment(t)
	eightiesWorld(environment.catalog)
	for _, method := range []string{"artist", "search", "album", "radio"} {
		environment.catalog.failing[method] = true
	}

	_, err := environment.engine.EraTracks(t.Context(), EraRequest{Radio: eightiesRadio()})

	if err == nil || errors.Is(err, ErrEraEmpty) {
		t.Errorf("err = %v, want the catalog's failure", err)
	}
}

func TestEraRadioNeedsASeedAndADecade(t *testing.T) {
	environment := newTestEnvironment(t)
	for _, radio := range []EraRadio{
		{Seed: EraSeed{Kind: EraSeedArtist}, Decade: 1980},
		{Seed: EraSeed{Kind: EraSeedGenre}, Decade: 1980},
		{Seed: EraSeed{Kind: EraSeedGenre, Name: "rock"}, Decade: 1985},
		{Seed: EraSeed{Kind: EraSeedGenre, Name: "rock"}},
	} {
		_, err := environment.engine.EraTracks(t.Context(), EraRequest{Radio: radio})
		if !errors.Is(err, ErrEraRadio) {
			t.Errorf("%+v: err = %v, want ErrEraRadio", radio, err)
		}
	}
}

func TestEraLabelsAndDecades(t *testing.T) {
	cases := map[int]string{1960: "60s", 1980: "80s", 1990: "90s", 2000: "2000s", 2020: "2020s"}
	for decade, want := range cases {
		if got := EraLabel(decade); got != want {
			t.Errorf("EraLabel(%d) = %q, want %q", decade, got, want)
		}
	}
	if EraDecadeOf(1987) != 1980 || EraDecadeOf(2000) != 2000 {
		t.Error("EraDecadeOf must round down to the decade")
	}
	if yearOfText("Single • 2024") != 2024 || yearOfText("Album") != 0 {
		t.Error("yearOfText must read a four-digit year or give 0")
	}
}
