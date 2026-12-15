package recommend

import (
	"context"
	"fmt"
	"math"
	"testing"
	"time"

	"github.com/letsmoe/drift/core/music"
)

// setSteering stores a steering or fails the test.
func (environment *testEnvironment) setSteering(t *testing.T, steering Steering) {
	t.Helper()
	err := environment.engine.SetSteering(context.Background(), steering)
	if err != nil {
		t.Fatalf("set steering: %v", err)
	}
}

// extension returns the video IDs autoplay would append after "last".
func (environment *testEnvironment) extension(t *testing.T) []string {
	t.Helper()
	last := makeTrack("last", "artist:last", "")
	tracks, err := environment.engine.Extend(context.Background(), nil, []music.Track{last})
	if err != nil {
		t.Fatalf("extend: %v", err)
	}
	ids := []string{}
	for _, track := range tracks {
		ids = append(ids, track.VideoID)
	}
	return ids
}

func TestSteeringIsNeutralByDefaultAndPersists(t *testing.T) {
	environment := newTestEnvironment(t)
	steering, err := environment.engine.Steering(context.Background())
	if err != nil || steering != (Steering{}) {
		t.Fatalf("default steering = %+v, error %v, want neutral", steering, err)
	}

	environment.setSteering(t, Steering{Novelty: 0.5, Energy: -0.25})
	reopened := New(environment.library, environment.catalog)
	steering, err = reopened.Steering(context.Background())
	if err != nil || steering != (Steering{Novelty: 0.5, Energy: -0.25}) {
		t.Fatalf("stored steering = %+v, error %v", steering, err)
	}
}

func TestSteeringIsClamped(t *testing.T) {
	environment := newTestEnvironment(t)
	environment.setSteering(t, Steering{Novelty: 7, Energy: math.NaN()})
	steering, err := environment.engine.Steering(context.Background())
	if err != nil || steering != (Steering{Novelty: 1, Energy: 0}) {
		t.Fatalf("steering = %+v, error %v, want {1 0}", steering, err)
	}
}

func TestExplorationIntervalFollowsNovelty(t *testing.T) {
	cases := map[float64]int{-1: 14, 0: 7, 1: 3}
	for novelty, want := range cases {
		got := Steering{Novelty: novelty}.explorationInterval()
		if got != want {
			t.Errorf("interval at novelty %v = %d, want %d", novelty, got, want)
		}
	}
}

func TestRerankReservesMoreExplorationSlotsWhenNoveltyRises(t *testing.T) {
	specs := [][3]string{}
	for index := range 20 {
		specs = append(specs, [3]string{SourceRadio, fmt.Sprintf("artist:%d", index), ""})
	}
	for index := range 10 {
		specs = append(specs, [3]string{SourceExplore, fmt.Sprintf("artist:new%d", index), ""})
	}
	cases := map[float64]int{-1: 0, 0: 1, 1: 4}
	for novelty, want := range cases {
		ranked := rerank(scoredItems(specs), Steering{Novelty: novelty})
		count := 0
		for _, item := range ranked[:12] {
			if isExploration(item.Source) {
				count++
			}
		}
		if count != want {
			t.Errorf("exploration items among the first 12 at novelty %v = %d, want %d", novelty, count, want)
		}
	}
}

func TestNoveltyAlignment(t *testing.T) {
	profile := &Profile{Artists: map[string]float64{"artist:loved": 1, "artist:hated": -1}, Albums: map[string]float64{}}
	cases := map[string]float64{"artist:unknown": 1, "artist:hated": 0}
	for artistID, want := range cases {
		assertClose(t, artistID, noveltyAlignment(makeTrack("v", artistID, ""), profile), want)
	}
	loved := noveltyAlignment(makeTrack("v", "artist:loved", ""), profile)
	if loved >= 0 {
		t.Errorf("a loved artist's alignment = %v, want negative", loved)
	}
}

func TestExtendFavorsKnownArtistsWhenSteeredFamiliarAndNewOnesWhenSteeredNew(t *testing.T) {
	environment := newTestEnvironment(t)
	environment.like(t, makeTrack("fav", "artist:fav", ""), time.Hour)
	environment.catalog.radios["last"] = []music.Track{
		makeTrack("stranger", "artist:stranger", ""),
		makeTrack("favorite", "artist:fav", ""),
	}

	cases := map[float64]string{-1: "favorite", 1: "stranger"}
	for novelty, want := range cases {
		environment.setSteering(t, Steering{Novelty: novelty})
		ids := environment.extension(t)
		if len(ids) != 2 || ids[0] != want {
			t.Errorf("extension at novelty %v = %v, want %s first", novelty, ids, want)
		}
	}
}

func TestFeedShiftsFromKnownToExploredSourcesWithNovelty(t *testing.T) {
	environment := newTestEnvironment(t)
	seedListening(t, environment)
	neutral := environment.feed(t)

	environment.setSteering(t, Steering{Novelty: 1})
	novel, err := environment.engine.Feed(context.Background(), 100, 0, false)
	if err != nil {
		t.Fatalf("feed: %v", err)
	}
	if itemByVideoID(novel, "new1").Score <= itemByVideoID(neutral, "new1").Score {
		t.Errorf("the explored artist's track did not gain: %v then %v", itemByVideoID(neutral, "new1").Score, itemByVideoID(novel, "new1").Score)
	}
	if itemByVideoID(novel, "top1").Score >= itemByVideoID(neutral, "top1").Score {
		t.Errorf("the known artist's track did not lose: %v then %v", itemByVideoID(neutral, "top1").Score, itemByVideoID(novel, "top1").Score)
	}
}

func TestSetSteeringDropsTheMemoizedFeed(t *testing.T) {
	environment := newTestEnvironment(t)
	seedListening(t, environment)
	ctx := context.Background()
	before, err := environment.engine.Feed(ctx, 100, 0, false)
	if err != nil {
		t.Fatalf("feed: %v", err)
	}

	environment.setSteering(t, Steering{Novelty: 1})
	after, err := environment.engine.Feed(ctx, 100, 0, false)
	if err != nil {
		t.Fatalf("feed: %v", err)
	}
	if itemByVideoID(before, "new1").Score == itemByVideoID(after, "new1").Score {
		t.Error("the feed was served from the memoized ranking after the steering changed")
	}
}

func TestEnergyOfReadsTitleAndAlbumWords(t *testing.T) {
	calmAlbum := makeTrack("v", "artist:a", "album:a")
	calmAlbum.Album.Name = "Lo-Fi Sessions"
	cases := []struct {
		track music.Track
		want  float64
	}{
		{music.Track{Title: "Midnight (Acoustic Version)"}, -1},
		{music.Track{Title: "Piano Ballad"}, -1},
		{music.Track{Title: "Summer Club Remix"}, 1},
		{music.Track{Title: "Piano Remix"}, 0},
		{music.Track{Title: "Plain Song"}, 0},
		{music.Track{Title: "Remixture"}, 0},
		{calmAlbum, -1},
	}
	for _, testCase := range cases {
		assertClose(t, testCase.track.Title, energyOf(testCase.track), testCase.want)
	}
}

func TestExtendOrdersByEnergySteering(t *testing.T) {
	environment := newTestEnvironment(t)
	environment.catalog.radios["last"] = []music.Track{
		{VideoID: "plain", Title: "Plain Song", Artists: []music.Artist{{ID: "artist:p", Name: "P"}}},
		{VideoID: "calm", Title: "Piano Ballad", Artists: []music.Artist{{ID: "artist:c", Name: "C"}}},
		{VideoID: "loud", Title: "Club Remix", Artists: []music.Artist{{ID: "artist:l", Name: "L"}}},
	}

	cases := map[float64][]string{
		-1: {"calm", "plain", "loud"},
		0:  {"plain", "calm", "loud"},
		1:  {"loud", "plain", "calm"},
	}
	for energy, want := range cases {
		environment.setSteering(t, Steering{Energy: energy})
		ids := environment.extension(t)
		if fmt.Sprint(ids) != fmt.Sprint(want) {
			t.Errorf("extension at energy %v = %v, want %v", energy, ids, want)
		}
	}
}

func TestMoodSearchesOnlyRunWhenEnergyLeansAndFeedTheFeed(t *testing.T) {
	environment := newTestEnvironment(t)
	seedListening(t, environment)
	environment.catalog.searches["workout songs"] = []music.Track{
		{VideoID: "pump", Title: "Gym Workout Anthem", Artists: []music.Artist{{ID: "artist:w", Name: "W"}}},
	}

	environment.setSteering(t, Steering{Energy: 0.2})
	environment.feed(t)
	if calls := environment.catalog.callCount("search"); calls != 0 {
		t.Fatalf("mood searches ran at energy 0.2: %d calls", calls)
	}

	environment.setSteering(t, Steering{Energy: 1})
	item := itemByVideoID(environment.feed(t), "pump")
	if item == nil || item.Source != SourceMood || item.Reason.Kind != ReasonMood {
		t.Fatalf("the mood track = %+v, want it served from %s", item, SourceMood)
	}
	if item.Reason.Text != "Energetic picks for you" {
		t.Errorf("reason = %q", item.Reason.Text)
	}
}

func TestMixAppliesSteering(t *testing.T) {
	environment := newTestEnvironment(t)
	seed := makeTrack("seed", "artist:seed", "")
	environment.catalog.radios["seed"] = []music.Track{
		{VideoID: "plain", Title: "Plain Song", Artists: []music.Artist{{ID: "artist:p", Name: "P"}}},
		{VideoID: "calm", Title: "Piano Ballad", Artists: []music.Artist{{ID: "artist:c", Name: "C"}}},
	}
	environment.setSteering(t, Steering{Energy: -1})

	tracks, err := environment.engine.Mix(context.Background(), []music.Track{seed}, nil, 2)
	if err != nil || len(tracks) != 2 || tracks[0].VideoID != "calm" {
		t.Fatalf("mix = %v, error %v, want the calm track first", tracks, err)
	}
}
