package recommend

import (
	"context"
	"fmt"
	"math"
	"strings"
	"testing"
	"time"

	"github.com/letsmoe/drift/core/music"
)

// clockAt is the hour of testNow's day (2026-06-01) in UTC.
func clockAt(hour, minute int) time.Time {
	return time.Date(2026, 6, 1, hour, minute, 0, 0, time.UTC)
}

// TestDaypartAtCoversTheDay checks the boundaries of the four dayparts.
func TestDaypartAtCoversTheDay(t *testing.T) {
	cases := []struct {
		hour    int
		minute  int
		daypart Daypart
	}{
		{4, 59, DaypartNight},
		{5, 0, DaypartMorning},
		{10, 59, DaypartMorning},
		{11, 0, DaypartDay},
		{16, 59, DaypartDay},
		{17, 0, DaypartEvening},
		{21, 59, DaypartEvening},
		{22, 0, DaypartNight},
		{0, 0, DaypartNight},
	}
	for _, testCase := range cases {
		got := DaypartAt(clockAt(testCase.hour, testCase.minute))
		if got != testCase.daypart {
			t.Errorf("%02d:%02d is %q, want %q", testCase.hour, testCase.minute, got, testCase.daypart)
		}
	}
}

// TestDaypartFollowsTheUsersTimeZone checks that the zone, not UTC, decides.
func TestDaypartFollowsTheUsersTimeZone(t *testing.T) {
	environment := newTestEnvironment(t)
	tokyo := time.FixedZone("Tokyo", 9*60*60)
	environment.engine.SetLocation(tokyo)
	// 12:00 UTC is 21:00 in Tokyo.
	if got := environment.engine.daypartAt(testNow); got != DaypartEvening {
		t.Errorf("daypart in Tokyo = %q, want %q", got, DaypartEvening)
	}
}

// TestCircularHourDistanceWrapsAroundMidnight checks the shorter way round.
func TestCircularHourDistanceWrapsAroundMidnight(t *testing.T) {
	assertClose(t, "23 to 1", circularHourDistance(23, 1), 2)
	assertClose(t, "1 to 23", circularHourDistance(1, 23), 2)
	assertClose(t, "6 to 18", circularHourDistance(6, 18), 12)
	assertClose(t, "same hour", circularHourDistance(9, 9), 0)
}

// playsAt builds count completed play signals of one track, one per day at the
// given hour, ending the day before now.
func playsAt(videoID string, hour, count int, now time.Time) []signal {
	signals := []signal{}
	for day := 1; day <= count; day++ {
		moment := time.Date(now.Year(), now.Month(), now.Day()-day, hour, 0, 0, 0, now.Location())
		signals = append(signals, signal{videoID: videoID, weight: weightCompletedPlay, at: moment, timed: true})
	}
	return signals
}

// TestHourLeanLeavesFlatHistoryAlone checks that tracks played around the
// clock keep their weight, whatever hour it is now.
func TestHourLeanLeavesFlatHistoryAlone(t *testing.T) {
	yesterday := clockAt(0, 0).AddDate(0, 0, -1)
	signals := []signal{}
	for hour := range 24 {
		moment := yesterday.Add(time.Duration(hour) * time.Hour)
		signals = append(signals,
			signal{videoID: "first", weight: weightCompletedPlay, at: moment, timed: true},
			signal{videoID: "second", weight: weightPartialPlay, at: moment, timed: true},
		)
	}
	for _, now := range []time.Time{clockAt(8, 0), clockAt(23, 0), clockAt(14, 30)} {
		weights := decayedTrackWeights(signals, now)
		for _, videoID := range []string{"first", "second"} {
			ratio := weights.leaning[videoID] / weights.allDay[videoID]
			if math.Abs(ratio-1) > 0.01 {
				t.Errorf("at %s the lean of %s is %.3f, want 1", now.Format("15:04"), videoID, ratio)
			}
		}
	}
}

// TestHourLeanIgnoresPlaysAtOneHourAndFewPlays checks the two cases where
// nothing can be learned about the hour.
func TestHourLeanIgnoresPlaysAtOneHourAndFewPlays(t *testing.T) {
	now := clockAt(23, 0)
	sameHour := decayedTrackWeights(playsAt("only", 23, 12, now), now)
	assertClose(t, "same hour", sameHour.leaning["only"], sameHour.allDay["only"])

	fewPlays := append(playsAt("night", 23, 4, now), playsAt("morning", 8, 3, now)...)
	weights := decayedTrackWeights(fewPlays, now)
	assertClose(t, "few plays", weights.leaning["night"], weights.allDay["night"])
	assertClose(t, "few plays", weights.leaning["morning"], weights.allDay["morning"])
}

// TestHourLeanCapsTheFactor checks that no play grows beyond the cap.
func TestHourLeanCapsTheFactor(t *testing.T) {
	now := clockAt(23, 0)
	signals := playsAt("night", 23, 2, now)
	signals = append(signals, playsAt("morning", 8, 60, now)...)
	lean := newHourLean(signals, now)
	if !lean.active {
		t.Fatal("the lean must be active with enough plays")
	}
	if factor := lean.factor(signals[0]); factor > daypartMaxFactor+1e-9 {
		t.Errorf("factor = %v, want at most %v", factor, daypartMaxFactor)
	}
}

// jazzAtNightTechnoInTheMorning plays three jazz tracks at 23:00 and three
// techno tracks at 08:00 on each of ten days before testNow.
func jazzAtNightTechnoInTheMorning(t *testing.T, environment *testEnvironment) {
	t.Helper()
	for day := 1; day <= 10; day++ {
		for index := 1; index <= 3; index++ {
			jazz := makeTrack(fmt.Sprintf("jazz%d", index), "artist:jazz", fmt.Sprintf("album:jazz%d", index))
			techno := makeTrack(fmt.Sprintf("techno%d", index), "artist:techno", fmt.Sprintf("album:techno%d", index))
			environment.play(t, jazz, testNow.Sub(time.Date(2026, 6, 1-day, 23, 0, 0, 0, time.UTC)))
			environment.play(t, techno, testNow.Sub(time.Date(2026, 6, 1-day, 8, 0, 0, 0, time.UTC)))
		}
	}
	for _, genre := range []string{"jazz", "techno"} {
		var radio []music.Track
		for index := 1; index <= 3; index++ {
			for related := 1; related <= 8; related++ {
				radio = append(radio, makeTrack(fmt.Sprintf("%s-radio%d-%d", genre, index, related), fmt.Sprintf("artist:%s%d-%d", genre, index, related), ""))
			}
			environment.catalog.radios[fmt.Sprintf("%s%d", genre, index)] = radio
			radio = nil
		}
	}
}

// TestProfileLeansTowardsTheCurrentHour is the jazz at night and techno in the
// morning user: the same history gives the matching lean at 23:00 and 08:00.
func TestProfileLeansTowardsTheCurrentHour(t *testing.T) {
	environment := newTestEnvironment(t)
	jazzAtNightTechnoInTheMorning(t, environment)

	environment.clock.set(clockAt(23, 0))
	night := profileOf(t, environment)
	if night.Artists["artist:jazz"] <= night.Artists["artist:techno"] {
		t.Errorf("at 23:00 jazz %.3f must lead techno %.3f", night.Artists["artist:jazz"], night.Artists["artist:techno"])
	}
	if !strings.HasPrefix(night.Seeds[0].VideoID, "jazz") {
		t.Errorf("at 23:00 the first seed is %q, want a jazz track", night.Seeds[0].VideoID)
	}

	environment.clock.set(clockAt(8, 0))
	morning := profileOf(t, environment)
	if morning.Artists["artist:techno"] <= morning.Artists["artist:jazz"] {
		t.Errorf("at 08:00 techno %.3f must lead jazz %.3f", morning.Artists["artist:techno"], morning.Artists["artist:jazz"])
	}
	if !strings.HasPrefix(morning.Seeds[0].VideoID, "techno") {
		t.Errorf("at 08:00 the first seed is %q, want a techno track", morning.Seeds[0].VideoID)
	}
}

// TestFeedOffersTheDaypartMix checks the reason of the leaning seeds' radios.
func TestFeedOffersTheDaypartMix(t *testing.T) {
	environment := newTestEnvironment(t)
	jazzAtNightTechnoInTheMorning(t, environment)

	cases := []struct {
		clock   time.Time
		radio   string
		title   string
		entity  string
		unliked string
	}{
		{clockAt(23, 0), "jazz-radio1-1", "Your night mix", "night", "techno-radio1-1"},
		{clockAt(8, 0), "techno-radio1-1", "Your morning mix", "morning", "jazz-radio1-1"},
	}
	for _, testCase := range cases {
		environment.clock.set(testCase.clock)
		items := environment.feed(t)
		item := itemByVideoID(items, testCase.radio)
		if item == nil {
			t.Fatalf("%s missing from the feed at %s", testCase.radio, testCase.clock.Format("15:04"))
		}
		if item.Reason.Kind != ReasonDaypart || item.Reason.Text != testCase.title || item.Reason.EntityID != testCase.entity {
			t.Errorf("at %s the reason of %s is %+v, want %q", testCase.clock.Format("15:04"), testCase.radio, item.Reason, testCase.title)
		}
		other := itemByVideoID(items, testCase.unliked)
		if other != nil && other.Reason.Kind == ReasonDaypart {
			t.Errorf("at %s the other genre must not be in the mix: %+v", testCase.clock.Format("15:04"), other.Reason)
		}
	}
}

// TestRowsGroupTheDaypartMixIntoOneRow checks the titled row.
func TestRowsGroupTheDaypartMixIntoOneRow(t *testing.T) {
	environment := newTestEnvironment(t)
	jazzAtNightTechnoInTheMorning(t, environment)
	environment.clock.set(clockAt(23, 0))

	feed, err := environment.engine.rankedFeed(context.Background(), feedCacheTTL)
	if err != nil {
		t.Fatalf("feed: %v", err)
	}
	var mixItems int
	for _, row := range groupRows(feed.scored, nil, 10, 40) {
		if row.Title == "Your night mix" {
			mixItems = len(row.Items)
		}
	}
	if mixItems != 24 {
		t.Errorf("night mix has %d items, want the 24 radio tracks of three seeds", mixItems)
	}
}

// TestFlatHistoryHasNoDaypartMix checks that listening at every hour gives the
// rows they had before.
func TestFlatHistoryHasNoDaypartMix(t *testing.T) {
	environment := newTestEnvironment(t)
	for hour := range 24 {
		for index := 1; index <= 3; index++ {
			track := makeTrack(fmt.Sprintf("flat%d", index), "artist:flat", fmt.Sprintf("album:flat%d", index))
			environment.play(t, track, testNow.Sub(time.Date(2026, 5, 31, hour, 0, 0, 0, time.UTC)))
		}
	}
	environment.catalog.radios["flat1"] = []music.Track{makeTrack("flat-radio", "artist:other", "")}
	for _, now := range []time.Time{clockAt(8, 0), clockAt(23, 0)} {
		environment.clock.set(now)
		for _, item := range environment.feed(t) {
			if item.Reason.Kind == ReasonDaypart {
				t.Errorf("at %s %s carries a daypart reason", now.Format("15:04"), item.Track.VideoID)
			}
		}
	}
}

// TestFeedIsRebuiltWhenTheDaypartChanges checks the memo key.
func TestFeedIsRebuiltWhenTheDaypartChanges(t *testing.T) {
	environment := newTestEnvironment(t)
	jazzAtNightTechnoInTheMorning(t, environment)
	ctx := context.Background()

	environment.clock.set(clockAt(21, 58))
	environment.feed(t)
	builtAt := environment.engine.cache.builtAt

	environment.clock.set(clockAt(21, 59))
	_, err := environment.engine.Feed(ctx, 10, 0, false)
	if err != nil {
		t.Fatalf("feed: %v", err)
	}
	if environment.engine.cache.builtAt != builtAt {
		t.Error("inside one daypart and the first page's age the ranking must be reused")
	}

	environment.clock.set(clockAt(22, 1))
	_, err = environment.engine.Feed(ctx, 10, 24, false)
	if err != nil {
		t.Fatalf("feed page: %v", err)
	}
	if environment.engine.cache.daypart != DaypartNight || !environment.engine.cache.builtAt.After(builtAt) {
		t.Errorf("the ranking must be rebuilt for the night, got %q built at %s", environment.engine.cache.daypart, environment.engine.cache.builtAt)
	}
}
