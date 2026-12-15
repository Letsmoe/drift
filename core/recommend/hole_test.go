package recommend

import (
	"context"
	"errors"
	"testing"
	"time"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
)

// addHoleArtist registers an artist page with four songs and the related artists.
func addHoleArtist(catalog *fakeCatalog, artistID string, related ...string) {
	songs := []music.Track{}
	for _, suffix := range []string{"a", "b", "c", "d"} {
		songs = append(songs, makeTrack(artistID+"-"+suffix, artistID, "album:"+artistID))
	}
	items := []music.Item{}
	for _, relatedID := range related {
		items = append(items, music.Item{Kind: music.ItemKindArtist, ID: relatedID, Title: "Name " + relatedID})
	}
	catalog.artists[artistID] = music.ArtistPage{
		ID: artistID, Name: "Name " + artistID, TopSongs: songs,
		Shelves: []music.Shelf{{Title: "Fans might also like", Items: items}},
	}
}

// holeArtistIDs lists the artists of the steps, in order.
func holeArtistIDs(hole Hole) []string {
	ids := []string{}
	for _, step := range hole.Steps {
		ids = append(ids, step.Artist.ID)
	}
	return ids
}

// holeCandidateIDs lists the candidates a step offers, chosen first.
func holeCandidateIDs(step HoleStep) []string {
	ids := []string{}
	for _, candidate := range step.Candidates {
		ids = append(ids, candidate.ID)
	}
	return ids
}

func assertIDs(t *testing.T, label string, got, want []string) {
	t.Helper()
	if len(got) != len(want) {
		t.Fatalf("%s = %v, want %v", label, got, want)
	}
	for index := range want {
		if got[index] != want[index] {
			t.Fatalf("%s = %v, want %v", label, got, want)
		}
	}
}

func TestStartHoleChainsRelatedArtistsWithoutRepeats(t *testing.T) {
	environment := newTestEnvironment(t)
	// b relates back to the seed and to c; the chain must not return to s.
	addHoleArtist(environment.catalog, "s", "b", "c")
	addHoleArtist(environment.catalog, "b", "s", "c", "d")
	addHoleArtist(environment.catalog, "c", "s", "b")
	addHoleArtist(environment.catalog, "d", "s")

	hole, err := environment.engine.StartHole(context.Background(), "s")
	if err != nil {
		t.Fatal(err)
	}

	assertIDs(t, "artists", holeArtistIDs(hole), []string{"s", "b", "c"})
	if !hole.Ended {
		t.Error("the chain ran out of related artists and must say so")
	}
	for _, step := range hole.Steps {
		if len(step.Tracks) != holeTracksPerStep {
			t.Errorf("step %s has %d songs, want %d", step.Artist.ID, len(step.Tracks), holeTracksPerStep)
		}
	}
}

func TestHoleStepOffersCandidatesAndChoosesTheFirst(t *testing.T) {
	environment := newTestEnvironment(t)
	addHoleArtist(environment.catalog, "s", "r1", "r2", "r3", "r4", "r5", "r6")
	for _, id := range []string{"r1", "r2", "r3", "r4", "r5", "r6"} {
		addHoleArtist(environment.catalog, id)
	}

	hole, err := environment.engine.StartHole(context.Background(), "s")
	if err != nil {
		t.Fatal(err)
	}

	second := hole.Steps[1]
	if len(second.Candidates) != holeCandidatesPerStep {
		t.Fatalf("candidates = %d, want %d", len(second.Candidates), holeCandidatesPerStep)
	}
	if second.Chosen != 0 || second.Candidates[0].ID != second.Artist.ID {
		t.Errorf("the chosen artist %s must lead the candidates %v", second.Artist.ID, second.Candidates)
	}
}

func TestHolePrefersUnknownArtistsAndFollowsNoveltySteering(t *testing.T) {
	ctx := context.Background()
	environment := newTestEnvironment(t)
	addHoleArtist(environment.catalog, "s", "known", "fresh")
	addHoleArtist(environment.catalog, "known")
	addHoleArtist(environment.catalog, "fresh")
	environment.like(t, makeTrack("loved", "known", "album:loved"), time.Hour)

	hole, err := environment.engine.StartHole(ctx, "s")
	if err != nil {
		t.Fatal(err)
	}
	assertIDs(t, "neutral", holeCandidateIDs(hole.Steps[1]), []string{"fresh", "known"})

	err = environment.engine.SetSteering(ctx, Steering{Novelty: -1})
	if err != nil {
		t.Fatal(err)
	}
	hole, err = environment.engine.StartHole(ctx, "s")
	if err != nil {
		t.Fatal(err)
	}
	assertIDs(t, "familiar", holeCandidateIDs(hole.Steps[1]), []string{"known", "fresh"})
}

func TestHoleSongsSkipDislikedAndRecentlyPlayedTracks(t *testing.T) {
	environment := newTestEnvironment(t)
	addHoleArtist(environment.catalog, "s")
	environment.dislike(t, makeTrack("s-a", "s", "album:s"), 2*time.Hour)
	environment.play(t, makeTrack("s-b", "s", "album:s"), 3*24*time.Hour)

	hole, err := environment.engine.StartHole(context.Background(), "s")
	if err != nil {
		t.Fatal(err)
	}

	got := []string{}
	for _, track := range hole.Steps[0].Tracks {
		got = append(got, track.VideoID)
	}
	assertIDs(t, "songs", got, []string{"s-c", "s-d"})
}

func TestHoleSongsComeBackAfterAWeek(t *testing.T) {
	environment := newTestEnvironment(t)
	addHoleArtist(environment.catalog, "s")
	environment.play(t, makeTrack("s-a", "s", "album:s"), 8*24*time.Hour)

	hole, err := environment.engine.StartHole(context.Background(), "s")
	if err != nil {
		t.Fatal(err)
	}

	if hole.Steps[0].Tracks[0].VideoID != "s-a" {
		t.Errorf("first song = %s, want s-a played over a week ago", hole.Steps[0].Tracks[0].VideoID)
	}
}

func TestHoleSkipsBlockedAndSonglessArtists(t *testing.T) {
	environment := newTestEnvironment(t)
	addHoleArtist(environment.catalog, "s", "blocked", "empty", "good")
	addHoleArtist(environment.catalog, "blocked")
	addHoleArtist(environment.catalog, "good")
	environment.catalog.artists["empty"] = music.ArtistPage{ID: "empty", Name: "Empty"}
	err := environment.library.BlockRecommendation(context.Background(), library.BlockArtist, "blocked", "Blocked")
	if err != nil {
		t.Fatal(err)
	}

	hole, err := environment.engine.StartHole(context.Background(), "s")
	if err != nil {
		t.Fatal(err)
	}

	assertIDs(t, "artists", holeArtistIDs(hole), []string{"s", "good"})
}

func TestExtendHoleAddsStepsAndKeepsTheOriginal(t *testing.T) {
	environment := newTestEnvironment(t)
	addHoleArtist(environment.catalog, "a", "b")
	addHoleArtist(environment.catalog, "b", "c")
	addHoleArtist(environment.catalog, "c", "d")
	addHoleArtist(environment.catalog, "d")
	started := Hole{ID: "h", Steps: []HoleStep{{Artist: music.Item{ID: "a"}, Tracks: []music.Track{makeTrack("a-a", "a", "")}}}}

	extended, err := environment.engine.ExtendHole(context.Background(), started, 2)
	if err != nil {
		t.Fatal(err)
	}

	assertIDs(t, "extended", holeArtistIDs(extended), []string{"a", "b", "c"})
	assertIDs(t, "original", holeArtistIDs(started), []string{"a"})
}

func TestExtendHoleFailsOnlyWithoutProgress(t *testing.T) {
	environment := newTestEnvironment(t)
	environment.catalog.failing["artist"] = true
	started := Hole{ID: "h", Steps: []HoleStep{{Artist: music.Item{ID: "a"}}}}

	_, err := environment.engine.ExtendHole(context.Background(), started, 2)

	if err == nil {
		t.Fatal("a catalog that is down must fail the extension")
	}
}

func TestChooseHoleBranchSwapsTheRestOfTheChain(t *testing.T) {
	ctx := context.Background()
	environment := newTestEnvironment(t)
	addHoleArtist(environment.catalog, "s", "x", "y")
	addHoleArtist(environment.catalog, "x", "x2")
	addHoleArtist(environment.catalog, "y", "y2")
	addHoleArtist(environment.catalog, "x2")
	addHoleArtist(environment.catalog, "y2")
	hole, err := environment.engine.StartHole(ctx, "s")
	if err != nil {
		t.Fatal(err)
	}
	assertIDs(t, "before", holeArtistIDs(hole), []string{"s", "x", "x2"})

	branched, err := environment.engine.ChooseHoleBranch(ctx, hole, 1, 1)
	if err != nil {
		t.Fatal(err)
	}

	assertIDs(t, "after", holeArtistIDs(branched), []string{"s", "y", "y2"})
	if branched.Steps[1].Chosen != 1 || branched.ID != hole.ID {
		t.Errorf("chosen = %d, id = %s", branched.Steps[1].Chosen, branched.ID)
	}
	assertIDs(t, "original", holeArtistIDs(hole), []string{"s", "x", "x2"})
}

func TestChooseHoleBranchRejectsBadChoices(t *testing.T) {
	environment := newTestEnvironment(t)
	hole := Hole{ID: "h", Steps: []HoleStep{{Artist: music.Item{ID: "a"}}, {Artist: music.Item{ID: "b"}, Candidates: []music.Item{{ID: "b"}}}}}
	cases := [][2]int{{0, 0}, {2, 0}, {1, 1}, {1, -1}}

	for _, choice := range cases {
		_, err := environment.engine.ChooseHoleBranch(context.Background(), hole, choice[0], choice[1])
		if !errors.Is(err, ErrHoleChoice) {
			t.Errorf("choice %v: error %v, want ErrHoleChoice", choice, err)
		}
	}
}

func TestHoleCachesArtistPages(t *testing.T) {
	environment := newTestEnvironment(t)
	addHoleArtist(environment.catalog, "s", "b")
	addHoleArtist(environment.catalog, "b")

	_, err := environment.engine.StartHole(context.Background(), "s")
	if err != nil {
		t.Fatal(err)
	}

	if calls := environment.catalog.callCount("artist"); calls != 2 {
		t.Errorf("artist page requests = %d, want 2 (s and b, each once)", calls)
	}
}

func TestHoleTracksFromStep(t *testing.T) {
	hole := Hole{Steps: []HoleStep{
		{Tracks: []music.Track{{VideoID: "1"}, {VideoID: "2"}}},
		{Tracks: []music.Track{{VideoID: "3"}}},
	}}

	if got := hole.TracksFrom(0); len(got) != 3 {
		t.Errorf("from 0: %d tracks, want 3", len(got))
	}
	if got := hole.TracksFrom(1); len(got) != 1 || got[0].VideoID != "3" {
		t.Errorf("from 1: %+v", got)
	}
	if got := hole.TracksFrom(5); len(got) != 0 {
		t.Errorf("from 5: %+v", got)
	}
}
