package library

import (
	"context"
	"errors"
	"slices"
	"testing"
	"time"

	"github.com/letsmoe/drift/core/music"
)

// smartToday is the moment the smart playlist tests evaluate at.
var smartToday = time.Date(2026, time.March, 31, 12, 0, 0, 0, time.UTC)

func daysBeforeToday(days int) time.Time {
	return smartToday.Add(-time.Duration(days) * 24 * time.Hour)
}

func smartTestTrack(videoID, title, artistID, artistName, albumID string, durationSeconds int) music.Track {
	return music.Track{
		VideoID:         videoID,
		Title:           title,
		Artists:         []music.Artist{{ID: artistID, Name: artistName}},
		Album:           &music.Album{ID: albumID, Name: "Album " + albumID},
		DurationSeconds: durationSeconds,
	}
}

func likeAt(t *testing.T, library *Library, clock *testClock, moment time.Time, track music.Track) {
	t.Helper()
	clock.current = moment
	err := library.SetRating(context.Background(), track, music.ItemKindSong, RatingLike)
	if err != nil {
		t.Fatal(err)
	}
}

func playTimes(t *testing.T, library *Library, clock *testClock, moment time.Time, track music.Track, times int, progressSeconds int) {
	t.Helper()
	for index := range times {
		recapPlay(t, library, clock, moment.Add(time.Duration(index)*time.Minute), track, music.ItemKindSong, progressSeconds)
	}
}

// smartFixture builds a small library:
//
//	a  liked 60 days ago, played 3 times 50 days ago         (Adele-like artist UC1, album A1, 200 s)
//	b  liked 3 days ago, played 6 times in the last 5 days   (UC1, album A1, 300 s)
//	c  only in a playlist, played once 40 days ago           (UC1, album A2, 100 s)
//	d  disliked                                              (UC1)
//	e  known to the cache only                               (UC1)
//	f  liked 10 days ago, never played                       (UC2 "Rare", album A3, 250 s)
//	g  liked 20 days ago, only skipped after 10 seconds      (UC3, album A3, 150 s)
func smartFixture(t *testing.T) (*Library, *testClock, string) {
	t.Helper()
	ctx := context.Background()
	library, clock := openTestLibrary(t)
	tracks := map[string]music.Track{
		"a": smartTestTrack("a", "Charlie", "UC1", "Common", "A1", 200),
		"b": smartTestTrack("b", "Alpha", "UC1", "Common", "A1", 300),
		"c": smartTestTrack("c", "Bravo", "UC1", "Common", "A2", 100),
		"d": smartTestTrack("d", "Delta", "UC1", "Common", "A2", 100),
		"e": smartTestTrack("e", "Echo", "UC1", "Common", "A2", 100),
		"f": smartTestTrack("f", "Foxtrot", "UC2", "Rare", "A3", 250),
		"g": smartTestTrack("g", "Golf", "UC3", "Skipper", "A3", 150),
	}
	likeAt(t, library, clock, daysBeforeToday(60), tracks["a"])
	likeAt(t, library, clock, daysBeforeToday(3), tracks["b"])
	likeAt(t, library, clock, daysBeforeToday(10), tracks["f"])
	likeAt(t, library, clock, daysBeforeToday(20), tracks["g"])
	clock.current = daysBeforeToday(45)
	err := library.SetRating(ctx, tracks["d"], music.ItemKindSong, RatingDislike)
	if err != nil {
		t.Fatal(err)
	}
	err = library.SaveTracks(ctx, []music.Track{tracks["e"]}, music.ItemKindSong)
	if err != nil {
		t.Fatal(err)
	}
	clock.current = daysBeforeToday(40)
	playlist, err := library.CreatePlaylist(ctx, "Mine")
	if err != nil {
		t.Fatal(err)
	}
	err = library.AddToPlaylist(ctx, playlist.ID, []music.Track{tracks["c"]})
	if err != nil {
		t.Fatal(err)
	}
	playTimes(t, library, clock, daysBeforeToday(50), tracks["a"], 3, 200)
	playTimes(t, library, clock, daysBeforeToday(5), tracks["b"], 6, 200)
	playTimes(t, library, clock, daysBeforeToday(40), tracks["c"], 1, 100)
	playTimes(t, library, clock, daysBeforeToday(2), tracks["g"], 1, 10)
	clock.current = smartToday
	return library, clock, playlist.ID
}

func evaluateIDs(t *testing.T, library *Library, rules SmartRules) []string {
	t.Helper()
	tracks, err := library.EvaluateSmartRules(context.Background(), rules)
	if err != nil {
		t.Fatal(err)
	}
	return videoIDsOf(tracks)
}

func sortedIDs(videoIDs []string) []string {
	sorted := slices.Clone(videoIDs)
	slices.Sort(sorted)
	return sorted
}

func assertSmartResult(t *testing.T, library *Library, rules SmartRules, want ...string) {
	t.Helper()
	got := sortedIDs(evaluateIDs(t, library, rules))
	if !slices.Equal(got, sortedIDs(want)) {
		t.Fatalf("rules %+v selected %v, want %v", rules.Conditions, got, sortedIDs(want))
	}
}

func TestSmartRulesWithoutConditionsSelectTheWholeLibrary(t *testing.T) {
	library, _, _ := smartFixture(t)
	// The disliked and the cache-only track are left out.
	assertSmartResult(t, library, SmartRules{}, "a", "b", "c", "f", "g")
}

func TestSmartLikedAndNotPlayedForDays(t *testing.T) {
	library, _, _ := smartFixture(t)
	rules := SmartRules{Conditions: []SmartCondition{{Kind: SmartLiked}, {Kind: SmartNotPlayedForDays, Days: 30}}}
	// b was played 5 days ago; g was only skipped, which is not a play.
	assertSmartResult(t, library, rules, "a", "f", "g")
}

func TestSmartMatchAnyAcceptsOneCondition(t *testing.T) {
	library, _, _ := smartFixture(t)
	rules := SmartRules{Match: SmartMatchAny, Conditions: []SmartCondition{
		{Kind: SmartPlayedInLastDays, Days: 10},
		{Kind: SmartDurationOver, Seconds: 240},
	}}
	assertSmartResult(t, library, rules, "b", "f")
}

func TestSmartPlayedAtLeastWithinAWindow(t *testing.T) {
	library, _, _ := smartFixture(t)
	within := SmartRules{Conditions: []SmartCondition{{Kind: SmartPlayedAtLeast, Count: 5, Days: 14}}}
	assertSmartResult(t, library, within, "b")
	ever := SmartRules{Conditions: []SmartCondition{{Kind: SmartPlayedAtLeast, Count: 3}}}
	assertSmartResult(t, library, ever, "a", "b")
}

func TestSmartAddedInLastDaysCountsLikesAndPlaylistAdds(t *testing.T) {
	library, _, _ := smartFixture(t)
	assertSmartResult(t, library, SmartRules{Conditions: []SmartCondition{{Kind: SmartAddedInLastDays, Days: 14}}}, "b", "f")
	assertSmartResult(t, library, SmartRules{Conditions: []SmartCondition{{Kind: SmartAddedInLastDays, Days: 45}}}, "b", "c", "f", "g")
}

func TestSmartArtistAndAlbumConditions(t *testing.T) {
	library, _, _ := smartFixture(t)
	byID := &SmartTarget{ID: "UC2", Name: "ignored"}
	assertSmartResult(t, library, SmartRules{Conditions: []SmartCondition{{Kind: SmartArtistIs, Target: byID}}}, "f")
	byName := &SmartTarget{Name: " common "}
	assertSmartResult(t, library, SmartRules{Conditions: []SmartCondition{{Kind: SmartArtistIs, Target: byName}}}, "a", "b", "c")
	assertSmartResult(t, library, SmartRules{Conditions: []SmartCondition{{Kind: SmartArtistIsNot, Target: byName}}}, "f", "g")
	assertSmartResult(t, library, SmartRules{Conditions: []SmartCondition{{Kind: SmartAlbumIs, Target: &SmartTarget{ID: "A3"}}}}, "f", "g")
	assertSmartResult(t, library, SmartRules{Conditions: []SmartCondition{{Kind: SmartAlbumIs, Target: &SmartTarget{Name: "album a1"}}}}, "a", "b")
}

func TestSmartArtistPlayedUnderLooksAtTheFirstArtist(t *testing.T) {
	library, _, _ := smartFixture(t)
	rules := SmartRules{Conditions: []SmartCondition{{Kind: SmartLiked}, {Kind: SmartArtistPlayedUnder, Count: 10}}}
	// UC1 has 10 counted plays, UC2 and UC3 have none.
	assertSmartResult(t, library, rules, "f", "g")
	recent := SmartRules{Conditions: []SmartCondition{{Kind: SmartLiked}, {Kind: SmartArtistPlayedUnder, Count: 10, Days: 14}}}
	assertSmartResult(t, library, recent, "a", "b", "f", "g")
}

func TestSmartDurationConditions(t *testing.T) {
	library, _, _ := smartFixture(t)
	assertSmartResult(t, library, SmartRules{Conditions: []SmartCondition{{Kind: SmartDurationUnder, Seconds: 200}}}, "c", "g")
	assertSmartResult(t, library, SmartRules{Conditions: []SmartCondition{{Kind: SmartDurationOver, Seconds: 200}}}, "b", "f")
}

func TestSmartPlaylistMembershipConditions(t *testing.T) {
	library, _, playlistID := smartFixture(t)
	target := &SmartTarget{ID: playlistID}
	assertSmartResult(t, library, SmartRules{Conditions: []SmartCondition{{Kind: SmartInPlaylist, Target: target}}}, "c")
	assertSmartResult(t, library, SmartRules{Conditions: []SmartCondition{{Kind: SmartNotInPlaylist, Target: target}}}, "a", "b", "f", "g")
}

func TestSmartSorts(t *testing.T) {
	library, _, _ := smartFixture(t)
	cases := map[SmartSort][]string{
		SmartSortMostPlayed:     {"b", "a", "c", "f", "g"},
		SmartSortRecentlyPlayed: {"b", "c", "a", "f", "g"},
		SmartSortRecentlyLiked:  {"b", "f", "g", "a", "c"},
		SmartSortTitle:          {"b", "c", "a", "f", "g"},
	}
	for sort, want := range cases {
		got := evaluateIDs(t, library, SmartRules{Sort: sort})
		// Ties between tracks without plays or likes fall back to the video ID.
		if !slices.Equal(got, want) {
			t.Errorf("sort %s gave %v, want %v", sort, got, want)
		}
	}
}

func TestSmartRandomSortIsStableForADay(t *testing.T) {
	library, clock, _ := smartFixture(t)
	rules := SmartRules{Sort: SmartSortRandom, Limit: 3}
	first := evaluateIDs(t, library, rules)
	clock.advance(time.Hour)
	second := evaluateIDs(t, library, rules)
	if len(first) != 3 || !slices.Equal(first, second) {
		t.Fatalf("same day gave %v then %v, want the same 3 tracks", first, second)
	}
	changed := false
	for day := 1; day <= 10 && !changed; day++ {
		clock.advance(24 * time.Hour)
		changed = !slices.Equal(first, evaluateIDs(t, library, rules))
	}
	if !changed {
		t.Errorf("random order never changed over ten days")
	}
}

func TestSmartLimitCutsTheList(t *testing.T) {
	library, _, _ := smartFixture(t)
	got := evaluateIDs(t, library, SmartRules{Sort: SmartSortMostPlayed, Limit: 2})
	if !slices.Equal(got, []string{"b", "a"}) {
		t.Errorf("limited most played = %v, want b and a", got)
	}
	count, err := library.CountSmartRules(context.Background(), SmartRules{Limit: 2})
	if err != nil || count != 2 {
		t.Errorf("count = %d (err %v), want 2", count, err)
	}
	count, err = library.CountSmartRules(context.Background(), SmartRules{Conditions: []SmartCondition{{Kind: SmartLiked}}})
	if err != nil || count != 4 {
		t.Errorf("count of liked = %d (err %v), want 4", count, err)
	}
}

func TestSmartRulesAreValidated(t *testing.T) {
	library, _, _ := smartFixture(t)
	invalid := []SmartRules{
		{Match: "some"},
		{Sort: "loudest"},
		{Limit: MaximumSmartLimit + 1},
		{Limit: -1},
		{Conditions: []SmartCondition{{Kind: "vibes"}}},
		{Conditions: []SmartCondition{{Kind: SmartNotPlayedForDays}}},
		{Conditions: []SmartCondition{{Kind: SmartPlayedAtLeast, Days: 3}}},
		{Conditions: []SmartCondition{{Kind: SmartArtistIs}}},
		{Conditions: []SmartCondition{{Kind: SmartInPlaylist, Target: &SmartTarget{Name: "no id"}}}},
	}
	for _, rules := range invalid {
		_, err := library.EvaluateSmartRules(context.Background(), rules)
		if !errors.Is(err, ErrInvalidSmartRules) {
			t.Errorf("rules %+v: error = %v, want ErrInvalidSmartRules", rules, err)
		}
	}
}

func TestSmartPlaylistLifecycle(t *testing.T) {
	ctx := context.Background()
	library, _, _ := smartFixture(t)
	var changes []Change
	library.OnChange(func(change Change) { changes = append(changes, change) })

	created, err := library.CreateSmartPlaylist(ctx, "  Likes  ", SmartRules{Conditions: []SmartCondition{{Kind: SmartLiked}}})
	if err != nil {
		t.Fatal(err)
	}
	if created.Name != "Likes" || created.Rules.Match != SmartMatchAll || created.Rules.Limit != DefaultSmartLimit {
		t.Fatalf("created = %+v, want trimmed name and default rules", created)
	}

	page, err := library.SmartPlaylistPage(ctx, created.ID)
	if err != nil {
		t.Fatal(err)
	}
	assertVideoIDs(t, page.Tracks, "b", "a", "f", "g")

	err = library.UpdateSmartPlaylist(ctx, created.ID, "Few", SmartRules{Conditions: []SmartCondition{{Kind: SmartLiked}}, Limit: 1})
	if err != nil {
		t.Fatal(err)
	}
	summaries, err := library.SmartPlaylists(ctx)
	if err != nil {
		t.Fatal(err)
	}
	if len(summaries) != 1 || summaries[0].Name != "Few" || summaries[0].TrackCount != 1 || !summaries[0].Smart {
		t.Fatalf("summaries = %+v, want one smart playlist of one track", summaries)
	}

	err = library.DeleteSmartPlaylist(ctx, created.ID)
	if err != nil {
		t.Fatal(err)
	}
	_, err = library.SmartPlaylistPage(ctx, created.ID)
	if !errors.Is(err, ErrNotFound) {
		t.Errorf("deleted playlist error = %v, want ErrNotFound", err)
	}
	err = library.DeleteSmartPlaylist(ctx, created.ID)
	if !errors.Is(err, ErrNotFound) {
		t.Errorf("second delete error = %v, want ErrNotFound", err)
	}
	if len(changes) != 3 || changes[0].Kind != ChangeSmartPlaylist || changes[0].ID != created.ID {
		t.Errorf("changes = %+v, want three smart playlist changes", changes)
	}
}

func TestSmartPlaylistNeedsANameAndValidRules(t *testing.T) {
	library, _, _ := smartFixture(t)
	_, err := library.CreateSmartPlaylist(context.Background(), "   ", SmartRules{})
	if err == nil {
		t.Error("blank name was accepted")
	}
	_, err = library.CreateSmartPlaylist(context.Background(), "Bad", SmartRules{Sort: "loudest"})
	if !errors.Is(err, ErrInvalidSmartRules) {
		t.Errorf("error = %v, want ErrInvalidSmartRules", err)
	}
}

func TestSmartPresetsAreValidAndAddable(t *testing.T) {
	ctx := context.Background()
	library, _, _ := smartFixture(t)
	presets := SmartPresets()
	if len(presets) != 4 {
		t.Fatalf("got %d presets, want 4", len(presets))
	}
	for _, preset := range presets {
		added, err := library.AddSmartPreset(ctx, preset.ID)
		if err != nil {
			t.Fatalf("add %s: %v", preset.ID, err)
		}
		if added.Name != preset.Name {
			t.Errorf("preset %s was added as %q", preset.ID, added.Name)
		}
	}
	_, err := library.AddSmartPreset(ctx, "nonsense")
	if !errors.Is(err, ErrNotFound) {
		t.Errorf("unknown preset error = %v, want ErrNotFound", err)
	}
}

func TestSmartPresetsSelectWhatTheyPromise(t *testing.T) {
	library, _, _ := smartFixture(t)
	selected := map[string][]string{}
	for _, preset := range SmartPresets() {
		selected[preset.ID] = sortedIDs(evaluateIDs(t, library, preset.Rules))
	}
	want := map[string][]string{
		"forgotten-favourites": {"a", "f", "g"},
		"on-repeat":            {"b"},
		"fresh-likes":          {"b", "f"},
		"deep-cuts":            {"f", "g"},
	}
	for presetID, ids := range want {
		if !slices.Equal(selected[presetID], ids) {
			t.Errorf("preset %s selected %v, want %v", presetID, selected[presetID], ids)
		}
	}
}
