package mobile

import (
	"testing"
	"time"
)

type recapJSON struct {
	Totals struct {
		ListeningSeconds int64
		Plays            int
		DistinctSongs    int
	}
	TopSongs []struct {
		Track     struct{ VideoID string }
		PlayCount int
	}
	TopArtists []struct{ Artist struct{ ID string } }
	TopAlbums  []struct{ Album struct{ ID string } }
	Days       []struct{ Date string }
	BusiestDay *struct{ Date string }
}

func playForRecap(t *testing.T, core *Core, trackJSON string, progressSeconds int) {
	t.Helper()
	playID, err := core.StartPlay(trackJSON, "song", "queue")
	if err != nil {
		t.Fatal(err)
	}
	err = core.UpdatePlay(playID, progressSeconds, true)
	if err != nil {
		t.Fatal(err)
	}
}

func TestRecapOfAnEmptyLibrary(t *testing.T) {
	core, _ := openTestCore(t)
	encoded, err := core.Recap("week", "", 0)
	if err != nil {
		t.Fatal(err)
	}
	recap := decodeInto[recapJSON](t, encoded)
	if recap.Totals.Plays != 0 || recap.BusiestDay != nil {
		t.Fatalf("recap = %s", encoded)
	}
	if len(recap.TopSongs) != 0 || len(recap.Days) != 0 {
		t.Fatalf("recap = %s", encoded)
	}
}

func TestRecapCountsTodaysPlaysInEveryPeriod(t *testing.T) {
	core, _ := openTestCore(t)
	playForRecap(t, core, `{"videoId":"vid1","title":"One","artists":[{"id":"UC1","name":"A"}],"album":{"id":"AL1","name":"Album"}}`, 100)
	playForRecap(t, core, `{"videoId":"vid1","title":"One","artists":[{"id":"UC1","name":"A"}],"album":{"id":"AL1","name":"Album"}}`, 50)
	playForRecap(t, core, `{"videoId":"vid2","title":"Two","artists":[{"id":"UC2","name":"B"}]}`, 20)

	for _, period := range []string{"week", "month", "year"} {
		encoded, err := core.Recap(period, "Europe/Berlin", 5)
		if err != nil {
			t.Fatalf("%s: %v", period, err)
		}
		recap := decodeInto[recapJSON](t, encoded)
		if recap.Totals.ListeningSeconds != 170 || recap.Totals.Plays != 3 || recap.Totals.DistinctSongs != 2 {
			t.Fatalf("%s totals = %s", period, encoded)
		}
		if len(recap.TopSongs) != 2 || recap.TopSongs[0].Track.VideoID != "vid1" || recap.TopSongs[0].PlayCount != 2 {
			t.Fatalf("%s songs = %s", period, encoded)
		}
		if len(recap.TopArtists) != 2 || len(recap.TopAlbums) != 1 || recap.TopAlbums[0].Album.ID != "AL1" {
			t.Fatalf("%s artists and albums = %s", period, encoded)
		}
		if len(recap.Days) != 1 || recap.BusiestDay == nil {
			t.Fatalf("%s days = %s", period, encoded)
		}
	}
}

func TestRecapRejectsBadInput(t *testing.T) {
	core, _ := openTestCore(t)
	_, err := core.Recap("decade", "", 0)
	if err == nil {
		t.Fatal("expected an error for an unknown period")
	}
	_, err = core.Recap("week", "Nowhere/Land", 0)
	if err == nil {
		t.Fatal("expected an error for an unknown time zone")
	}
	_, err = core.RecapRange("yesterday", "today", "", 0)
	if err == nil {
		t.Fatal("expected an error for a malformed range")
	}
}

func TestRecapRangeOnlyCoversTheRange(t *testing.T) {
	core, _ := openTestCore(t)
	playForRecap(t, core, `{"videoId":"vid1","title":"One"}`, 60)

	now := time.Now().UTC()
	encoded, err := core.RecapRange(now.Add(-time.Hour).Format(time.RFC3339), now.Add(time.Hour).Format(time.RFC3339), "", 0)
	if err != nil {
		t.Fatal(err)
	}
	if decodeInto[recapJSON](t, encoded).Totals.Plays != 1 {
		t.Fatalf("recap around now = %s", encoded)
	}
	encoded, err = core.RecapRange(now.Add(-48*time.Hour).Format(time.RFC3339), now.Add(-24*time.Hour).Format(time.RFC3339), "", 0)
	if err != nil {
		t.Fatal(err)
	}
	if decodeInto[recapJSON](t, encoded).Totals.Plays != 0 {
		t.Fatalf("recap of two days ago = %s", encoded)
	}
}
