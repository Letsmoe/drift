package recommend

import (
	"errors"
	"fmt"
	"slices"
	"testing"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
)

func TestInterpretVibeReadsMoodsActivitiesAndWeather(t *testing.T) {
	cases := []struct {
		phrase string
		themes []string
		energy float64
		name   string
	}{
		{"rainy sunday", []string{ThemeRain, ThemeCalm}, -0.8, "Rainy Sunday"},
		{"late night drive", []string{ThemeNight, ThemeDrive}, 0, "Late Night Drive"},
		{"  focus   for studying ", []string{ThemeFocus}, -0.6, "Focus For Studying"},
		{"workout", []string{ThemeWorkout}, 0.9, "Workout"},
		{"sunday morning", []string{ThemeMorning}, -0.3, "Sunday Morning"},
	}
	for _, testCase := range cases {
		vibe := InterpretVibe(testCase.phrase)

		if !slices.Equal(vibe.Themes, testCase.themes) {
			t.Errorf("%q themes = %v, want %v", testCase.phrase, vibe.Themes, testCase.themes)
		}
		assertClose(t, testCase.phrase+" energy", vibe.Steering.Energy, testCase.energy)
		if vibe.Name != testCase.name {
			t.Errorf("%q name = %q, want %q", testCase.phrase, vibe.Name, testCase.name)
		}
	}
}

func TestInterpretVibeLeansNoveltyFromWords(t *testing.T) {
	assertClose(t, "new jazz", InterpretVibe("new jazz").Steering.Novelty, 0.7)
	assertClose(t, "old favorites", InterpretVibe("favorites chill").Steering.Novelty, -0.7)
	assertClose(t, "words of one group count once", InterpretVibe("new fresh discover").Steering.Novelty, 0.7)
	assertClose(t, "sums clamp", InterpretVibe("workout party").Steering.Energy, 1)
}

func TestInterpretVibeReadsDecadesInDigitsAndWords(t *testing.T) {
	cases := map[string]int{
		"80s rock": 1980, "1990s hits": 1990, "00s pop": 2000, "10s": 2010, "eighties disco": 1980,
		"2020s": 2020, "rock": 0, "1985s": 0,
	}
	for phrase, want := range cases {
		got := InterpretVibe(phrase).Decade
		if got != want {
			t.Errorf("%q decade = %d, want %d", phrase, got, want)
		}
	}
}

func TestInterpretVibeDerivesSearchesPhraseFirst(t *testing.T) {
	vibe := InterpretVibe("rainy sunday")

	want := []string{"rainy sunday", "rainy day songs", "lazy sunday songs", "cozy rainy day acoustic"}
	if !slices.Equal(vibe.Queries, want) {
		t.Errorf("queries = %v, want %v", vibe.Queries, want)
	}
}

func TestInterpretVibeSearchesTheDecadeAndKeepsUnknownWords(t *testing.T) {
	vibe := InterpretVibe("80s paris")

	if !slices.Equal(vibe.Known, []string{"80s"}) {
		t.Errorf("known = %v, want [80s]", vibe.Known)
	}
	if !slices.Equal(vibe.Terms, []string{"paris"}) {
		t.Errorf("terms = %v, want [paris]", vibe.Terms)
	}
	if !slices.Contains(vibe.Queries, "1980s paris songs") {
		t.Errorf("queries = %v, want one for the decade and the term", vibe.Queries)
	}
	if !slices.Contains(vibe.Cues, "paris") {
		t.Errorf("cues = %v, want the unknown word", vibe.Cues)
	}
}

func TestInterpretVibeFallsThroughToPlainSearchTerms(t *testing.T) {
	vibe := InterpretVibe("paris cafe")

	if len(vibe.Themes) != 0 || vibe.Steering != (Steering{}) {
		t.Errorf("unknown words must not steer: themes %v steering %+v", vibe.Themes, vibe.Steering)
	}
	want := []string{"paris cafe", "paris cafe songs"}
	if !slices.Equal(vibe.Queries, want) {
		t.Errorf("queries = %v, want %v", vibe.Queries, want)
	}
}

func TestInterpretVibeBoundsTheSearchesAndTheLength(t *testing.T) {
	vibe := InterpretVibe("rainy night workout party drive study sad happy dreamy angry")

	if len(vibe.Queries) != vibeMaxQueries {
		t.Errorf("%d queries, want at most %d", len(vibe.Queries), vibeMaxQueries)
	}
	long := InterpretVibe(repeatText("a", vibeMaxPhraseLength*2))
	if len([]rune(long.Phrase)) > vibeMaxPhraseLength {
		t.Errorf("phrase has %d runes, want at most %d", len([]rune(long.Phrase)), vibeMaxPhraseLength)
	}
}

func repeatText(text string, count int) string {
	result := ""
	for range count {
		result += text
	}
	return result
}

func TestInterpretVibeBlankPhraseIsEmpty(t *testing.T) {
	vibe := InterpretVibe("   ")

	if vibe.Phrase != "" || len(vibe.Queries) != 0 {
		t.Errorf("blank phrase = %+v, want nothing", vibe)
	}
}

func TestEveryVocabularyWordIsLowerCaseAndEntriesStayInRange(t *testing.T) {
	for word, entry := range vibeVocabulary {
		if word != wordsOfJoined(word) {
			t.Errorf("word %q is not in the form wordsOf produces", word)
		}
		if entry.energy < -1 || entry.energy > 1 || entry.novelty < -1 || entry.novelty > 1 {
			t.Errorf("word %q leans out of range: %+v", word, entry)
		}
		if vibeStopWords[word] {
			t.Errorf("word %q is both known and a stop word", word)
		}
	}
}

// wordsOfJoined normalizes a vocabulary key the way phrases are read.
func wordsOfJoined(key string) string {
	result := ""
	for index, word := range wordsOf(key) {
		if index > 0 {
			result += " "
		}
		result += word
	}
	return result
}

// titled builds a track with its own title, by one artist on one album.
func titled(videoID, title, artistID, albumIdentifier string) music.Track {
	track := makeTrack(videoID, artistID, albumIdentifier)
	track.Title = title
	return track
}

// rainyWorld fills the catalog for the phrase "rainy sunday": two song
// searches, a playlist whose title fits and one that does not.
func rainyWorld(catalog *fakeCatalog) {
	catalog.searches["rainy sunday"] = []music.Track{
		titled("s1", "Sunday Rain", "a1", "al1"), titled("s2", "Slow Day", "a2", "al2"), titled("s3", "Umbrella Walk", "a3", "al3"),
	}
	catalog.searches["rainy day songs"] = []music.Track{
		titled("s2", "Slow Day", "a2", "al2"), titled("s4", "Grey Skies", "a4", "al4"),
	}
	catalog.results["rainy sunday"] = music.SearchResults{Shelves: []music.Shelf{{Title: "Playlists", Items: []music.Item{
		{Kind: music.ItemKindPlaylist, ID: "VLrain", Title: "Rainy Sunday Chill"},
		{Kind: music.ItemKindPlaylist, ID: "VLother", Title: "Gym Hits 2026"},
	}}}}
	catalog.playlists["VLrain"] = music.PlaylistPage{ID: "VLrain", Tracks: []music.Track{
		titled("p1", "Drizzle", "a5", "al5"), titled("p2", "Wet Streets", "a6", "al6"),
	}}
	catalog.playlists["VLother"] = music.PlaylistPage{ID: "VLother", Tracks: []music.Track{titled("g1", "Lift", "a7", "al7")}}
}

func vibeVideoIDs(t *testing.T, environment *testEnvironment, phrase string) []string {
	t.Helper()
	mix, err := environment.engine.VibeTracks(t.Context(), VibeRequest{Phrase: phrase})
	if err != nil {
		t.Fatal(err)
	}
	return videoIDsOf(mix.Tracks)
}

func TestVibeTracksMixSearchesAndMatchingPlaylists(t *testing.T) {
	environment := newTestEnvironment(t)
	rainyWorld(environment.catalog)

	mix, err := environment.engine.VibeTracks(t.Context(), VibeRequest{Phrase: "rainy sunday"})
	if err != nil {
		t.Fatal(err)
	}

	ids := videoIDsOf(mix.Tracks)
	for _, want := range []string{"s1", "s2", "s3", "s4", "p1", "p2"} {
		if !slices.Contains(ids, want) {
			t.Errorf("mix %v lacks %s", ids, want)
		}
	}
	if slices.Contains(ids, "g1") {
		t.Errorf("mix %v holds a song of a playlist whose title does not fit", ids)
	}
	if mix.Vibe.Name != "Rainy Sunday" {
		t.Errorf("name = %q, want Rainy Sunday", mix.Vibe.Name)
	}
	if environment.catalog.callCount("playlist") != 1 {
		t.Errorf("%d playlists read, want only the matching one", environment.catalog.callCount("playlist"))
	}
}

func TestVibeTracksAreSongsOnlyOnceAndAtMostForty(t *testing.T) {
	environment := newTestEnvironment(t)
	for _, query := range []string{"rain", "rainy day songs", "cozy rainy day acoustic"} {
		tracks := []music.Track{}
		for index := range 20 {
			label := fmt.Sprintf("%s-%d", query, index)
			tracks = append(tracks, titled(label, "Rain", "artist-"+label, "album-"+label))
		}
		environment.catalog.searches[query] = append(tracks, titled("rain-0", "Rain", "artist-rain-0", "album-rain-0"))
	}

	ids := vibeVideoIDs(t, environment, "rain")

	if len(ids) != vibeStartLimit {
		t.Errorf("%d songs, want %d", len(ids), vibeStartLimit)
	}
	seen := map[string]bool{}
	for _, id := range ids {
		if seen[id] {
			t.Errorf("%s twice", id)
		}
		seen[id] = true
	}
}

func TestVibeTracksLeaveOutDislikedHiddenBlockedAndExcluded(t *testing.T) {
	environment := newTestEnvironment(t)
	rainyWorld(environment.catalog)
	ctx := t.Context()
	environment.dislike(t, titled("s1", "Sunday Rain", "a1", "al1"), 0)
	err := environment.library.BlockRecommendation(ctx, library.BlockTrack, "s3", "Umbrella Walk")
	if err != nil {
		t.Fatal(err)
	}
	err = environment.library.BlockRecommendation(ctx, library.BlockArtist, "a5", "Name a5")
	if err != nil {
		t.Fatal(err)
	}

	mix, err := environment.engine.VibeTracks(ctx, VibeRequest{Phrase: "rainy sunday", Exclude: map[string]bool{"s4": true}})
	if err != nil {
		t.Fatal(err)
	}

	ids := videoIDsOf(mix.Tracks)
	for _, banned := range []string{"s1", "s3", "p1", "s4"} {
		if slices.Contains(ids, banned) {
			t.Errorf("mix %v holds %s", ids, banned)
		}
	}
	if !slices.Contains(ids, "s2") || !slices.Contains(ids, "p2") {
		t.Errorf("mix %v lost songs that were allowed", ids)
	}
}

func TestVibeTracksRankLovedArtistsAndCueWordsFirst(t *testing.T) {
	environment := newTestEnvironment(t)
	loved := titled("loved", "Anything", "fav", "favalbum")
	environment.like(t, loved, 0)
	environment.play(t, loved, 0)
	environment.catalog.searches["calm"] = []music.Track{
		titled("plain", "Anything Else", "b1", "balbum"), titled("cued", "Calm Water", "b2", "balbum2"), titled("fav-song", "Other", "fav", "favalbum2"),
	}

	ids := vibeVideoIDs(t, environment, "calm")

	if len(ids) < 3 || ids[len(ids)-1] != "plain" {
		t.Errorf("order = %v, want the plain song last", ids)
	}
}

func TestVibeTracksMixInTheUsersOwnSongsThatFit(t *testing.T) {
	environment := newTestEnvironment(t)
	environment.catalog.searches["rainy sunday"] = []music.Track{titled("s1", "Sunday Rain", "a1", "al1")}
	owned := titled("owned", "Rain On Me", "o1", "oal1")
	other := titled("other", "Sunshine Boulevard", "o2", "oal2")
	environment.like(t, owned, 0)
	environment.like(t, other, 0)

	ids := vibeVideoIDs(t, environment, "rainy sunday")

	if !slices.Contains(ids, "owned") {
		t.Errorf("mix %v lacks the liked song that fits", ids)
	}
	if slices.Contains(ids, "other") {
		t.Errorf("mix %v holds a liked song that does not fit", ids)
	}
}

func TestVibeTracksMixInOwnSongsThatFitTheEnergyLean(t *testing.T) {
	environment := newTestEnvironment(t)
	environment.catalog.searches["workout"] = []music.Track{titled("w1", "Anything", "w", "wal")}
	energetic := titled("remix", "Big Club Remix", "o1", "oal1")
	calm := titled("piano", "Quiet Piano", "o2", "oal2")
	environment.like(t, energetic, 0)
	environment.like(t, calm, 0)

	ids := vibeVideoIDs(t, environment, "workout")

	if !slices.Contains(ids, "remix") || slices.Contains(ids, "piano") {
		t.Errorf("mix %v, want the energetic liked song and not the calm one", ids)
	}
}

func TestVibeTracksKeepOnlyTheNamedDecade(t *testing.T) {
	environment := newTestEnvironment(t)
	environment.catalog.searches["80s rock"] = []music.Track{
		titled("old", "Old", "a1", "al80"), titled("new", "New", "a2", "al00"), titled("bare", "Bare", "a3", ""),
	}
	environment.catalog.searches["1980s songs"] = nil
	addAlbumPage(environment.catalog, "al80", "1984")
	addAlbumPage(environment.catalog, "al00", "2003")

	ids := vibeVideoIDs(t, environment, "80s rock")

	if !slices.Contains(ids, "old") || !slices.Contains(ids, "bare") || slices.Contains(ids, "new") {
		t.Errorf("mix %v, want the 80s and the unknown year but not the 2000s", ids)
	}
	if ids[0] != "old" {
		t.Errorf("mix %v, want the song with a known year in the decade first", ids)
	}
}

func TestVibeTracksUseTheirOwnSteeringAndLeaveTheStoredOneAlone(t *testing.T) {
	environment := newTestEnvironment(t)
	ctx := t.Context()
	err := environment.engine.SetSteering(ctx, Steering{Novelty: 0.5, Energy: 0.25})
	if err != nil {
		t.Fatal(err)
	}
	environment.catalog.searches["calm"] = []music.Track{
		titled("loud", "Big Club Remix", "a1", "al1"), titled("soft", "Quiet Piano", "a2", "al2"),
	}

	ids := vibeVideoIDs(t, environment, "calm")

	if ids[0] != "soft" {
		t.Errorf("order = %v, want the calm song first for a calm phrase", ids)
	}
	stored, err := environment.engine.Steering(ctx)
	if err != nil {
		t.Fatal(err)
	}
	if stored != (Steering{Novelty: 0.5, Energy: 0.25}) {
		t.Errorf("stored steering = %+v, the vibe must not change it", stored)
	}
}

func TestVibeTracksAskTheCatalogOnceAndAreBounded(t *testing.T) {
	environment := newTestEnvironment(t)
	rainyWorld(environment.catalog)

	vibeVideoIDs(t, environment, "rainy sunday")
	first := environment.catalog.callCount("search") + environment.catalog.callCount("search-all") + environment.catalog.callCount("playlist")
	vibeVideoIDs(t, environment, "rainy sunday")
	second := environment.catalog.callCount("search") + environment.catalog.callCount("search-all") + environment.catalog.callCount("playlist")

	if first > vibeMaxQueries+vibePlaylistSearches+vibeMinedPlaylists {
		t.Errorf("%d catalog calls, want at most %d", first, vibeMaxQueries+vibePlaylistSearches+vibeMinedPlaylists)
	}
	if second != first {
		t.Errorf("a repeat made %d new catalog calls, want none (cached)", second-first)
	}
}

func TestVibeTracksSkipPlaylistsWhenTheCatalogCannotSearchThem(t *testing.T) {
	environment := newTestEnvironment(t)
	songsOnly := struct{ Catalog }{environment.catalog}
	engine := New(environment.library, songsOnly, WithClock(environment.clock.now), WithLocation(testNow.Location()))
	environment.catalog.searches["rain"] = []music.Track{titled("s1", "Rain", "a1", "al1")}

	mix, err := engine.VibeTracks(t.Context(), VibeRequest{Phrase: "rain"})
	if err != nil {
		t.Fatal(err)
	}

	if len(mix.Tracks) != 1 {
		t.Errorf("mix = %v, want the one searched song", videoIDsOf(mix.Tracks))
	}
}

func TestVibeTracksFailures(t *testing.T) {
	environment := newTestEnvironment(t)

	_, err := environment.engine.VibeTracks(t.Context(), VibeRequest{Phrase: "  "})
	if !errors.Is(err, ErrVibePhrase) {
		t.Errorf("blank phrase error = %v, want ErrVibePhrase", err)
	}
	_, err = environment.engine.VibeTracks(t.Context(), VibeRequest{Phrase: "nothing here"})
	if !errors.Is(err, ErrVibeEmpty) {
		t.Errorf("empty catalog error = %v, want ErrVibeEmpty", err)
	}
	environment.catalog.failing["search"] = true
	_, err = environment.engine.VibeTracks(t.Context(), VibeRequest{Phrase: "another phrase"})
	if err == nil || errors.Is(err, ErrVibeEmpty) {
		t.Errorf("failing catalog error = %v, want the catalog's failure", err)
	}
}

func TestVibeTracksExtendWithTheRadioOfTheLastSong(t *testing.T) {
	environment := newTestEnvironment(t)
	rainyWorld(environment.catalog)
	environment.catalog.radios["s1"] = []music.Track{titled("r1", "Drip", "a8", "al8"), titled("s1", "Sunday Rain", "a1", "al1")}
	anchor := titled("s1", "Sunday Rain", "a1", "al1")

	mix, err := environment.engine.VibeTracks(t.Context(), VibeRequest{
		Phrase: "rainy sunday", Anchor: &anchor, Exclude: map[string]bool{"s1": true, "s2": true}, Limit: vibeExtendLimit,
	})
	if err != nil {
		t.Fatal(err)
	}

	ids := videoIDsOf(mix.Tracks)
	if !slices.Contains(ids, "r1") || slices.Contains(ids, "s1") || slices.Contains(ids, "s2") {
		t.Errorf("extension = %v, want the radio song and none of the played ones", ids)
	}
}
