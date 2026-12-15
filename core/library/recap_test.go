package library

import (
	"context"
	"testing"
	"time"

	"github.com/letsmoe/drift/core/music"
)

func recapTrack(videoID, artistID, albumID string) music.Track {
	track := testTrack(videoID)
	track.Artists = []music.Artist{{ID: artistID, Name: "Artist " + artistID}}
	track.Album = &music.Album{ID: albumID, Name: "Album " + albumID}
	return track
}

// recapPlay records a play that began at the given moment and got progressSeconds far.
func recapPlay(t *testing.T, library *Library, clock *testClock, startedAt time.Time, track music.Track, kind music.ItemKind, progressSeconds int) {
	t.Helper()
	ctx := context.Background()
	clock.current = startedAt
	playID, err := library.StartPlay(ctx, track, kind, "queue")
	if err != nil {
		t.Fatal(err)
	}
	err = library.UpdatePlay(ctx, playID, progressSeconds, false)
	if err != nil {
		t.Fatal(err)
	}
}

func recapDate(day int, hour int) time.Time {
	return time.Date(2026, time.March, day, hour, 0, 0, 0, time.UTC)
}

func TestRecapOptionsForCalendarPeriods(t *testing.T) {
	// 2026-03-11 is a Wednesday.
	now := time.Date(2026, time.March, 11, 15, 0, 0, 0, time.UTC)

	week, err := RecapOptionsFor(RecapWeek, now, time.UTC)
	if err != nil {
		t.Fatal(err)
	}
	if !week.Since.Equal(recapDate(9, 0)) || !week.Until.Equal(recapDate(16, 0)) {
		t.Fatalf("week = %v to %v", week.Since, week.Until)
	}
	// Wednesday 15:00 is 2 days 15 hours into the week; last week is compared over the same span.
	if !week.PreviousSince.Equal(recapDate(2, 0)) || !week.PreviousUntil.Equal(recapDate(4, 15)) {
		t.Fatalf("previous week = %v to %v", week.PreviousSince, week.PreviousUntil)
	}

	month, err := RecapOptionsFor(RecapMonth, now, time.UTC)
	if err != nil {
		t.Fatal(err)
	}
	if !month.Since.Equal(recapDate(1, 0)) || !month.Until.Equal(time.Date(2026, time.April, 1, 0, 0, 0, 0, time.UTC)) {
		t.Fatalf("month = %v to %v", month.Since, month.Until)
	}
	if !month.PreviousSince.Equal(time.Date(2026, time.February, 1, 0, 0, 0, 0, time.UTC)) {
		t.Fatalf("previous month starts %v", month.PreviousSince)
	}

	year, err := RecapOptionsFor(RecapYear, now, time.UTC)
	if err != nil {
		t.Fatal(err)
	}
	if year.Since.Year() != 2026 || year.Until.Year() != 2027 || year.PreviousSince.Year() != 2025 {
		t.Fatalf("year = %v to %v, previous from %v", year.Since, year.Until, year.PreviousSince)
	}
}

func TestRecapOptionsForSundayBelongsToTheWeekBefore(t *testing.T) {
	sunday := time.Date(2026, time.March, 15, 23, 0, 0, 0, time.UTC)
	week, err := RecapOptionsFor(RecapWeek, sunday, time.UTC)
	if err != nil {
		t.Fatal(err)
	}
	if !week.Since.Equal(recapDate(9, 0)) {
		t.Fatalf("week starts %v, want Monday 2026-03-09", week.Since)
	}
}

func TestRecapOptionsForUsesTheLocation(t *testing.T) {
	berlin, err := time.LoadLocation("Europe/Berlin")
	if err != nil {
		t.Skip("no time zone data")
	}
	// Sunday 23:30 UTC is already Monday 00:30 in Berlin.
	now := time.Date(2026, time.March, 8, 23, 30, 0, 0, time.UTC)
	week, err := RecapOptionsFor(RecapWeek, now, berlin)
	if err != nil {
		t.Fatal(err)
	}
	if week.Since.Day() != 9 || week.Since.Hour() != 0 || week.Since.Location() != berlin {
		t.Fatalf("week starts %v", week.Since)
	}
}

func TestRecapOptionsForRejectsUnknownPeriod(t *testing.T) {
	_, err := RecapOptionsFor("decade", time.Now(), time.UTC)
	if err == nil {
		t.Fatal("expected an error for an unknown period")
	}
}

func TestRecapRejectsAnEmptyRange(t *testing.T) {
	library, _ := openTestLibrary(t)
	_, err := library.Recap(context.Background(), RecapOptions{Since: recapDate(2, 0), Until: recapDate(2, 0)})
	if err == nil {
		t.Fatal("expected an error for an empty range")
	}
}

func TestRecapOfNothingIsEmpty(t *testing.T) {
	library, _ := openTestLibrary(t)
	recap, err := library.Recap(context.Background(), RecapOptions{Since: recapDate(2, 0), Until: recapDate(9, 0)})
	if err != nil {
		t.Fatal(err)
	}
	if recap.Totals != (RecapTotals{}) || recap.BusiestDay != nil {
		t.Fatalf("recap = %+v", recap)
	}
	if len(recap.TopSongs) != 0 || len(recap.TopArtists) != 0 || len(recap.TopAlbums) != 0 || len(recap.Days) != 0 {
		t.Fatalf("recap = %+v", recap)
	}
}

func TestRecapSumsListeningFromProgress(t *testing.T) {
	library, clock := openTestLibrary(t)
	first := recapTrack("a", "UC1", "AL1")
	second := recapTrack("b", "UC2", "AL1")
	third := recapTrack("c", "UC3", "AL3")
	recapPlay(t, library, clock, recapDate(3, 10), first, music.ItemKindSong, 100)
	recapPlay(t, library, clock, recapDate(3, 11), first, music.ItemKindSong, 50)
	recapPlay(t, library, clock, recapDate(4, 10), second, music.ItemKindSong, 120)
	recapPlay(t, library, clock, recapDate(5, 10), third, music.ItemKindSong, 30)

	recap, err := library.Recap(context.Background(), RecapOptions{Since: recapDate(2, 0), Until: recapDate(9, 0)})
	if err != nil {
		t.Fatal(err)
	}
	want := RecapTotals{ListeningSeconds: 300, Plays: 4, DistinctSongs: 3, DistinctArtists: 3}
	if recap.Totals != want {
		t.Fatalf("totals = %+v, want %+v", recap.Totals, want)
	}
	assertRecapSongs(t, recap.TopSongs, "a", "b", "c")
	if recap.TopSongs[0].ListeningSeconds != 150 || recap.TopSongs[0].PlayCount != 2 {
		t.Fatalf("top song = %+v", recap.TopSongs[0])
	}
}

func assertRecapSongs(t *testing.T, songs []RecapSong, want ...string) {
	t.Helper()
	got := []string{}
	for _, song := range songs {
		got = append(got, song.Track.VideoID)
	}
	if len(got) != len(want) {
		t.Fatalf("songs = %v, want %v", got, want)
	}
	for index := range want {
		if got[index] != want[index] {
			t.Fatalf("songs = %v, want %v", got, want)
		}
	}
}

func TestRecapRanksArtistsAndAlbumsByListeningTime(t *testing.T) {
	library, clock := openTestLibrary(t)
	// Album AL1 has two songs by different artists; AL2 has one long listened song.
	recapPlay(t, library, clock, recapDate(3, 10), recapTrack("a", "UC1", "AL1"), music.ItemKindSong, 100)
	recapPlay(t, library, clock, recapDate(3, 11), recapTrack("b", "UC2", "AL1"), music.ItemKindSong, 90)
	recapPlay(t, library, clock, recapDate(3, 12), recapTrack("c", "UC1", "AL2"), music.ItemKindSong, 120)

	recap, err := library.Recap(context.Background(), RecapOptions{Since: recapDate(2, 0), Until: recapDate(9, 0)})
	if err != nil {
		t.Fatal(err)
	}
	if len(recap.TopArtists) != 2 || recap.TopArtists[0].Artist.ID != "UC1" || recap.TopArtists[0].ListeningSeconds != 220 || recap.TopArtists[0].PlayCount != 2 {
		t.Fatalf("artists = %+v", recap.TopArtists)
	}
	if recap.TopArtists[0].Thumbnails[0].URL != "https://img/c" {
		t.Fatalf("artist cover = %+v, want the cover of the most listened song", recap.TopArtists[0].Thumbnails)
	}
	if len(recap.TopAlbums) != 2 || recap.TopAlbums[0].Album.ID != "AL1" || recap.TopAlbums[0].ListeningSeconds != 190 {
		t.Fatalf("albums = %+v", recap.TopAlbums)
	}
	if recap.TopAlbums[0].Thumbnails[0].URL != "https://img/a" || recap.TopAlbums[1].Album.ID != "AL2" {
		t.Fatalf("albums = %+v", recap.TopAlbums)
	}
}

func TestRecapCreditsEveryArtistOfASong(t *testing.T) {
	library, clock := openTestLibrary(t)
	duet := recapTrack("a", "UC1", "AL1")
	duet.Artists = append(duet.Artists, music.Artist{ID: "UC2", Name: "Artist UC2"})
	recapPlay(t, library, clock, recapDate(3, 10), duet, music.ItemKindSong, 60)

	recap, err := library.Recap(context.Background(), RecapOptions{Since: recapDate(2, 0), Until: recapDate(9, 0)})
	if err != nil {
		t.Fatal(err)
	}
	if len(recap.TopArtists) != 2 || recap.TopArtists[1].ListeningSeconds != 60 || recap.Totals.DistinctArtists != 2 {
		t.Fatalf("recap = %+v", recap)
	}
	if recap.Totals.ListeningSeconds != 60 {
		t.Fatalf("listening seconds = %d, a duet is still 60 seconds", recap.Totals.ListeningSeconds)
	}
}

func TestRecapIgnoresPlaysWithoutProgressAndKeepsEpisodesOutOfTheLists(t *testing.T) {
	library, clock := openTestLibrary(t)
	recapPlay(t, library, clock, recapDate(3, 10), recapTrack("a", "UC1", "AL1"), music.ItemKindSong, 0)
	recapPlay(t, library, clock, recapDate(3, 11), recapTrack("b", "UC2", "AL2"), music.ItemKindSong, 40)
	recapPlay(t, library, clock, recapDate(3, 12), recapTrack("episode", "UC3", "AL3"), music.ItemKindEpisode, 600)

	recap, err := library.Recap(context.Background(), RecapOptions{Since: recapDate(2, 0), Until: recapDate(9, 0)})
	if err != nil {
		t.Fatal(err)
	}
	want := RecapTotals{ListeningSeconds: 640, Plays: 2, DistinctSongs: 1, DistinctArtists: 1}
	if recap.Totals != want {
		t.Fatalf("totals = %+v, want %+v", recap.Totals, want)
	}
	assertRecapSongs(t, recap.TopSongs, "b")
}

func TestRecapBoundsAreSinceInclusiveUntilExclusive(t *testing.T) {
	library, clock := openTestLibrary(t)
	track := recapTrack("a", "UC1", "AL1")
	recapPlay(t, library, clock, recapDate(2, 0).Add(-time.Second), track, music.ItemKindSong, 10)
	recapPlay(t, library, clock, recapDate(2, 0), track, music.ItemKindSong, 20)
	recapPlay(t, library, clock, recapDate(9, 0), track, music.ItemKindSong, 40)

	recap, err := library.Recap(context.Background(), RecapOptions{Since: recapDate(2, 0), Until: recapDate(9, 0)})
	if err != nil {
		t.Fatal(err)
	}
	if recap.Totals.ListeningSeconds != 20 || recap.Totals.Plays != 1 {
		t.Fatalf("totals = %+v", recap.Totals)
	}
}

func TestRecapComparesToThePeriodBefore(t *testing.T) {
	library, clock := openTestLibrary(t)
	track := recapTrack("a", "UC1", "AL1")
	// Previous week (2026-03-02 to 2026-03-09): 60 seconds. This week: 90 seconds.
	recapPlay(t, library, clock, recapDate(3, 10), track, music.ItemKindSong, 60)
	recapPlay(t, library, clock, recapDate(10, 10), track, music.ItemKindSong, 90)

	recap, err := library.Recap(context.Background(), RecapOptions{Since: recapDate(9, 0), Until: recapDate(16, 0)})
	if err != nil {
		t.Fatal(err)
	}
	if recap.Totals.ListeningSeconds != 90 || recap.Previous.ListeningSeconds != 60 || recap.Previous.Plays != 1 {
		t.Fatalf("totals %+v, previous %+v", recap.Totals, recap.Previous)
	}
	if !recap.PreviousSince.Equal(recapDate(2, 0)) || !recap.PreviousUntil.Equal(recapDate(9, 0)) {
		t.Fatalf("previous = %v to %v", recap.PreviousSince, recap.PreviousUntil)
	}
}

func TestPeriodRecapComparesTheSameSpanOfTheLastPeriod(t *testing.T) {
	library, clock := openTestLibrary(t)
	track := recapTrack("a", "UC1", "AL1")
	// Now is Wednesday 2026-03-11 12:00 (the library's clock). Last week up to Wednesday noon
	// counts, last Thursday does not.
	recapPlay(t, library, clock, recapDate(3, 10), track, music.ItemKindSong, 60)
	recapPlay(t, library, clock, recapDate(5, 10), track, music.ItemKindSong, 500)
	recapPlay(t, library, clock, recapDate(10, 10), track, music.ItemKindSong, 90)
	clock.current = recapDate(11, 12)

	recap, err := library.PeriodRecap(context.Background(), RecapWeek, time.UTC, 0)
	if err != nil {
		t.Fatal(err)
	}
	if recap.Totals.ListeningSeconds != 90 || recap.Previous.ListeningSeconds != 60 {
		t.Fatalf("totals %+v, previous %+v", recap.Totals, recap.Previous)
	}
}

func TestRecapFindsTheBusiestDayInTheLocalTimeZone(t *testing.T) {
	library, clock := openTestLibrary(t)
	track := recapTrack("a", "UC1", "AL1")
	tokyo := time.FixedZone("UTC+9", 9*60*60)
	// 20:00 UTC on the 3rd is 05:00 on the 4th in UTC+9.
	recapPlay(t, library, clock, recapDate(3, 20), track, music.ItemKindSong, 100)
	recapPlay(t, library, clock, recapDate(4, 1), track, music.ItemKindSong, 80)
	recapPlay(t, library, clock, recapDate(6, 1), track, music.ItemKindSong, 50)

	recap, err := library.Recap(context.Background(), RecapOptions{Since: recapDate(2, 0), Until: recapDate(9, 0), Location: tokyo})
	if err != nil {
		t.Fatal(err)
	}
	if len(recap.Days) != 2 || recap.Days[0].Date != "2026-03-04" || recap.Days[1].Date != "2026-03-06" {
		t.Fatalf("days = %+v", recap.Days)
	}
	if recap.BusiestDay == nil || recap.BusiestDay.Date != "2026-03-04" || recap.BusiestDay.ListeningSeconds != 180 || recap.BusiestDay.Plays != 2 {
		t.Fatalf("busiest day = %+v", recap.BusiestDay)
	}
}

func TestRecapLimitsTheTopLists(t *testing.T) {
	library, clock := openTestLibrary(t)
	for index, videoID := range []string{"a", "b", "c", "d"} {
		recapPlay(t, library, clock, recapDate(3, 10+index), recapTrack(videoID, "UC"+videoID, "AL"+videoID), music.ItemKindSong, 10*(index+1))
	}

	recap, err := library.Recap(context.Background(), RecapOptions{Since: recapDate(2, 0), Until: recapDate(9, 0), Limit: 2})
	if err != nil {
		t.Fatal(err)
	}
	assertRecapSongs(t, recap.TopSongs, "d", "c")
	if len(recap.TopArtists) != 2 || len(recap.TopAlbums) != 2 {
		t.Fatalf("artists %d, albums %d, want 2 each", len(recap.TopArtists), len(recap.TopAlbums))
	}
	if recap.Totals.DistinctSongs != 4 {
		t.Fatalf("distinct songs = %d, limits only cut the lists", recap.Totals.DistinctSongs)
	}
}
