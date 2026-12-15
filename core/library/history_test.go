package library

import (
	"context"
	"testing"
	"time"

	"github.com/letsmoe/drift/core/music"
)

// playTrack records a finished play one minute after the previous one.
func playTrack(t *testing.T, library *Library, clock *testClock, videoID string, progressSeconds int, completed bool) {
	t.Helper()
	ctx := context.Background()
	clock.advance(time.Minute)
	playID, err := library.StartPlay(ctx, testTrack(videoID), music.ItemKindSong, "queue")
	if err != nil {
		t.Fatal(err)
	}
	err = library.UpdatePlay(ctx, playID, progressSeconds, completed)
	if err != nil {
		t.Fatal(err)
	}
}

func historyVideoIDs(entries []PlayedTrack) []string {
	videoIDs := []string{}
	for _, entry := range entries {
		videoIDs = append(videoIDs, entry.Track.VideoID)
	}
	return videoIDs
}

func assertHistory(t *testing.T, page HistoryPage, want ...string) {
	t.Helper()
	got := historyVideoIDs(page.Entries)
	if len(got) != len(want) {
		t.Fatalf("history = %v, want %v", got, want)
	}
	for index := range want {
		if got[index] != want[index] {
			t.Fatalf("history = %v, want %v", got, want)
		}
	}
}

func TestHistoryIsNewestFirstWithProgress(t *testing.T) {
	ctx := context.Background()
	library, clock := openTestLibrary(t)
	playTrack(t, library, clock, "a", 200, true)
	playTrack(t, library, clock, "b", 15, false)

	page, err := library.History(ctx, HistoryOptions{})
	if err != nil {
		t.Fatal(err)
	}
	assertHistory(t, page, "b", "a")
	if page.Cursor != "" {
		t.Fatalf("cursor = %q, want empty on the last page", page.Cursor)
	}
	newest := page.Entries[0]
	if newest.ProgressSeconds != 15 || newest.Completed || newest.PlayCount != 1 {
		t.Fatalf("newest = %+v", newest)
	}
	if !newest.PlayedAt.Equal(clock.current) {
		t.Fatalf("playedAt = %v, want %v", newest.PlayedAt, clock.current)
	}
	if page.Entries[1].ProgressSeconds != 200 || !page.Entries[1].Completed {
		t.Fatalf("older = %+v", page.Entries[1])
	}
}

func TestHistoryCollapsesConsecutiveRepeats(t *testing.T) {
	ctx := context.Background()
	library, clock := openTestLibrary(t)
	for _, videoID := range []string{"a", "b", "b", "b", "a"} {
		playTrack(t, library, clock, videoID, 30, false)
	}

	page, err := library.History(ctx, HistoryOptions{})
	if err != nil {
		t.Fatal(err)
	}
	assertHistory(t, page, "a", "b", "a")
	if page.Entries[1].PlayCount != 3 {
		t.Fatalf("repeat count = %d, want 3", page.Entries[1].PlayCount)
	}
	if page.Entries[1].PlayID != 4 {
		t.Fatalf("repeat play id = %d, want the newest play of the run (4)", page.Entries[1].PlayID)
	}
}

func TestHistoryPagesWithoutSplittingARepeat(t *testing.T) {
	ctx := context.Background()
	library, clock := openTestLibrary(t)
	for _, videoID := range []string{"a", "b", "b", "c", "c", "c", "d"} {
		playTrack(t, library, clock, videoID, 30, false)
	}

	first, err := library.History(ctx, HistoryOptions{Limit: 2})
	if err != nil {
		t.Fatal(err)
	}
	assertHistory(t, first, "d", "c")
	if first.Cursor == "" || first.Entries[1].PlayCount != 3 {
		t.Fatalf("first page = %+v", first)
	}
	second, err := library.History(ctx, HistoryOptions{Limit: 2, Cursor: first.Cursor})
	if err != nil {
		t.Fatal(err)
	}
	assertHistory(t, second, "b", "a")
	if second.Entries[0].PlayCount != 2 || second.Cursor != "" {
		t.Fatalf("second page = %+v", second)
	}
}

func TestHistoryPagesAcrossEqualTimestamps(t *testing.T) {
	ctx := context.Background()
	library, clock := openTestLibrary(t)
	for _, videoID := range []string{"a", "b", "c"} {
		_, err := library.StartPlay(ctx, testTrack(videoID), music.ItemKindSong, "queue")
		if err != nil {
			t.Fatal(err)
		}
	}

	seen := []string{}
	cursor := ""
	for range 3 {
		page, err := library.History(ctx, HistoryOptions{Limit: 1, Cursor: cursor})
		if err != nil {
			t.Fatal(err)
		}
		seen = append(seen, historyVideoIDs(page.Entries)...)
		cursor = page.Cursor
	}
	if len(seen) != 3 || seen[0] != "c" || seen[1] != "b" || seen[2] != "a" {
		t.Fatalf("seen = %v, clock %v", seen, clock.current)
	}
	if cursor != "" {
		t.Fatalf("cursor = %q after the last entry", cursor)
	}
}

func TestHistoryWindow(t *testing.T) {
	ctx := context.Background()
	library, clock := openTestLibrary(t)
	playTrack(t, library, clock, "a", 30, false)
	since := clock.current.Add(time.Minute)
	playTrack(t, library, clock, "b", 30, false)
	playTrack(t, library, clock, "c", 30, false)
	until := clock.current
	playTrack(t, library, clock, "d", 30, false)

	page, err := library.History(ctx, HistoryOptions{Since: since, Until: until})
	if err != nil {
		t.Fatal(err)
	}
	assertHistory(t, page, "b")
}

func TestHistoryEmptyAndInvalidCursor(t *testing.T) {
	ctx := context.Background()
	library, _ := openTestLibrary(t)
	page, err := library.History(ctx, HistoryOptions{})
	if err != nil {
		t.Fatal(err)
	}
	if page.Entries == nil || len(page.Entries) != 0 || page.Cursor != "" {
		t.Fatalf("empty history = %+v", page)
	}
	_, err = library.History(ctx, HistoryOptions{Cursor: "garbage"})
	if err == nil {
		t.Fatal("invalid cursor was accepted")
	}
}
