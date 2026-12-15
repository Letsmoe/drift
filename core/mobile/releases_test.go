package mobile

import (
	"context"
	"errors"
	"strconv"
	"testing"
	"time"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
	"github.com/letsmoe/drift/core/releases"
)

type releaseCatalog struct {
	pages map[string]music.ArtistPage
}

func (catalog releaseCatalog) Artist(_ context.Context, browseID string) (music.ArtistPage, error) {
	page, found := catalog.pages[browseID]
	if !found {
		return music.ArtistPage{}, errors.New("unknown artist")
	}
	return page, nil
}

// openReleasesCore is a core following one artist with two albums out in 2026.
func openReleasesCore(t *testing.T) *Core {
	t.Helper()
	core, _ := openTestCore(t)
	err := core.library.Save(t.Context(), music.Item{Kind: music.ItemKindArtist, ID: "UC1", Title: "One"})
	if err != nil {
		t.Fatal(err)
	}
	thisYear := strconv.Itoa(time.Now().Year())
	catalog := releaseCatalog{pages: map[string]music.ArtistPage{"UC1": {
		Name: "One",
		Shelves: []music.Shelf{{Title: "Albums", Items: []music.Item{
			{Kind: music.ItemKindAlbum, ID: "MPREb_a", Title: "A", Subtitle: thisYear},
			{Kind: music.ItemKindAlbum, ID: "MPREb_b", Title: "B", Subtitle: thisYear},
		}}},
	}}}
	core.releases = releases.New(core.library, catalog, core.engine)
	return core
}

func TestRefreshReleasesListsThemAsJSON(t *testing.T) {
	core := openReleasesCore(t)

	added, err := core.RefreshReleases()
	if err != nil {
		t.Fatal(err)
	}
	if got := decodeInto[[]library.Release](t, added); len(got) != 2 {
		t.Fatalf("added = %+v, want 2", got)
	}

	listed, err := core.Releases()
	if err != nil {
		t.Fatal(err)
	}
	releasesFound := decodeInto[[]library.Release](t, listed)
	if len(releasesFound) != 2 || releasesFound[0].ArtistName != "One" || releasesFound[0].Seen {
		t.Fatalf("listed = %+v", releasesFound)
	}
}

func TestMarkReleasesSeenLowersTheUnseenCount(t *testing.T) {
	core := openReleasesCore(t)
	_, err := core.RefreshReleases()
	if err != nil {
		t.Fatal(err)
	}

	err = core.MarkReleasesSeen(`["MPREb_a"]`)
	if err != nil {
		t.Fatal(err)
	}
	count, err := core.UnseenReleaseCount()
	if err != nil || count != 1 {
		t.Fatalf("unseen = %d, %v, want 1", count, err)
	}
	err = core.MarkAllReleasesSeen()
	if err != nil {
		t.Fatal(err)
	}
	count, err = core.UnseenReleaseCount()
	if err != nil || count != 0 {
		t.Fatalf("unseen after all = %d, %v, want 0", count, err)
	}
}

func TestTakeReleaseAnnouncementsReturnsEachOnce(t *testing.T) {
	core := openReleasesCore(t)
	_, err := core.RefreshReleases()
	if err != nil {
		t.Fatal(err)
	}

	first, err := core.TakeReleaseAnnouncements()
	if err != nil {
		t.Fatal(err)
	}
	if got := decodeInto[[]library.Release](t, first); len(got) != 2 {
		t.Fatalf("first take = %+v, want 2", got)
	}
	second, err := core.TakeReleaseAnnouncements()
	if err != nil || second != "[]" {
		t.Fatalf("second take = %s, %v, want none", second, err)
	}
}

func TestMarkReleasesSeenRejectsBadJSON(t *testing.T) {
	core := openReleasesCore(t)
	err := core.MarkReleasesSeen("{")
	if err == nil {
		t.Fatal("accepted malformed ID list")
	}
}
