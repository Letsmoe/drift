package library

import (
	"testing"
	"time"

	"github.com/letsmoe/drift/core/music"
)

func testRelease(id string, year int) Release {
	return Release{
		ID:         id,
		Kind:       ReleaseAlbum,
		Title:      "Title " + id,
		ArtistID:   "UC1",
		ArtistName: "Artist",
		Year:       year,
		Thumbnails: []music.Thumbnail{{URL: "https://img/" + id, Width: 226, Height: 226}},
	}
}

func releaseIDs(releases []Release) []string {
	ids := []string{}
	for _, release := range releases {
		ids = append(ids, release.ID)
	}
	return ids
}

func TestSaveReleasesReturnsOnlyNewOnes(t *testing.T) {
	library, clock := openTestLibrary(t)
	ctx := t.Context()

	added, err := library.SaveReleases(ctx, []Release{testRelease("a", 2026), testRelease("b", 2026)})
	if err != nil || len(added) != 2 {
		t.Fatalf("first save = %v, %v, want 2 added", releaseIDs(added), err)
	}
	firstSeen := clock.now()

	clock.advance(24 * time.Hour)
	renamed := testRelease("a", 2026)
	renamed.Title = "Renamed"
	added, err = library.SaveReleases(ctx, []Release{renamed, testRelease("c", 2026)})
	if err != nil || len(added) != 1 || added[0].ID != "c" {
		t.Fatalf("second save = %v, %v, want only c", releaseIDs(added), err)
	}

	stored, err := library.Releases(ctx, ReleaseFilter{})
	if err != nil || len(stored) != 3 {
		t.Fatalf("stored = %v, %v", releaseIDs(stored), err)
	}
	for _, release := range stored {
		if release.ID == "a" && (release.Title != "Renamed" || !release.FirstSeenAt.Equal(firstSeen)) {
			t.Errorf("a = %+v, want the new title and the first first-seen time", release)
		}
	}
}

func TestReleasesFilterBySeenTimeAndYear(t *testing.T) {
	library, clock := openTestLibrary(t)
	ctx := t.Context()

	_, err := library.SaveReleases(ctx, []Release{testRelease("old", 2026), testRelease("ancient", 2019)})
	if err != nil {
		t.Fatal(err)
	}
	clock.advance(90 * 24 * time.Hour)
	_, err = library.SaveReleases(ctx, []Release{testRelease("fresh", 2026), testRelease("undated", 0)})
	if err != nil {
		t.Fatal(err)
	}

	filter := ReleaseFilter{Since: clock.now().Add(-60 * 24 * time.Hour), MinYear: 2026}
	stored, err := library.Releases(ctx, filter)
	if err != nil {
		t.Fatal(err)
	}
	got := releaseIDs(stored)
	if len(got) != 2 || got[0] == "old" || got[1] == "old" {
		t.Errorf("releases = %v, want fresh and undated only", got)
	}
}

func TestMarkReleasesSeen(t *testing.T) {
	library, _ := openTestLibrary(t)
	ctx := t.Context()
	_, err := library.SaveReleases(ctx, []Release{testRelease("a", 2026), testRelease("b", 2026)})
	if err != nil {
		t.Fatal(err)
	}

	err = library.MarkReleasesSeen(ctx, []string{"a", "missing"})
	if err != nil {
		t.Fatal(err)
	}
	count, err := library.UnseenReleaseCount(ctx, ReleaseFilter{})
	if err != nil || count != 1 {
		t.Fatalf("unseen = %d, %v, want 1", count, err)
	}

	err = library.MarkAllReleasesSeen(ctx)
	if err != nil {
		t.Fatal(err)
	}
	count, err = library.UnseenReleaseCount(ctx, ReleaseFilter{})
	if err != nil || count != 0 {
		t.Fatalf("unseen after all = %d, %v, want 0", count, err)
	}
}

func TestTakeReleaseAnnouncementsOnce(t *testing.T) {
	library, _ := openTestLibrary(t)
	ctx := t.Context()
	_, err := library.SaveReleases(ctx, []Release{testRelease("a", 2026), testRelease("b", 2026)})
	if err != nil {
		t.Fatal(err)
	}
	err = library.MarkReleasesSeen(ctx, []string{"b"})
	if err != nil {
		t.Fatal(err)
	}

	taken, err := library.TakeReleaseAnnouncements(ctx, ReleaseFilter{})
	if err != nil || len(taken) != 1 || taken[0].ID != "a" {
		t.Fatalf("first take = %v, %v, want only a", releaseIDs(taken), err)
	}
	taken, err = library.TakeReleaseAnnouncements(ctx, ReleaseFilter{})
	if err != nil || len(taken) != 0 {
		t.Fatalf("second take = %v, %v, want none", releaseIDs(taken), err)
	}
}
