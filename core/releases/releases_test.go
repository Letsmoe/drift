package releases

import (
	"context"
	"errors"
	"path/filepath"
	"sync"
	"testing"
	"time"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
	"github.com/letsmoe/drift/core/recommend"
)

var testNow = time.Date(2026, 6, 1, 12, 0, 0, 0, time.UTC)

type testClock struct {
	mutex   sync.Mutex
	current time.Time
}

func (clock *testClock) now() time.Time {
	clock.mutex.Lock()
	defer clock.mutex.Unlock()
	return clock.current
}

func (clock *testClock) advance(duration time.Duration) {
	clock.mutex.Lock()
	defer clock.mutex.Unlock()
	clock.current = clock.current.Add(duration)
}

type fakeCatalog struct {
	mutex   sync.Mutex
	pages   map[string]music.ArtistPage
	failing map[string]bool
	calls   map[string]int
}

func (catalog *fakeCatalog) Artist(_ context.Context, browseID string) (music.ArtistPage, error) {
	catalog.mutex.Lock()
	defer catalog.mutex.Unlock()
	catalog.calls[browseID]++
	if catalog.failing[browseID] {
		return music.ArtistPage{}, errors.New("catalog down")
	}
	return catalog.pages[browseID], nil
}

type fakeTaste struct {
	profile *recommend.Profile
}

func (taste fakeTaste) Profile(context.Context) (*recommend.Profile, error) {
	return taste.profile, nil
}

type environment struct {
	library *library.Library
	catalog *fakeCatalog
	taste   fakeTaste
	clock   *testClock
	service *Service
}

func newEnvironment(t *testing.T) *environment {
	t.Helper()
	clock := &testClock{current: testNow}
	lib, err := library.Open(t.Context(), filepath.Join(t.TempDir(), "library.db"), library.WithClock(clock.now))
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { _ = lib.Close() })
	catalog := &fakeCatalog{pages: map[string]music.ArtistPage{}, failing: map[string]bool{}, calls: map[string]int{}}
	taste := fakeTaste{profile: &recommend.Profile{
		Artists:        map[string]float64{},
		ArtistNames:    map[string]string{},
		BlockedArtists: map[string]bool{},
	}}
	service := New(lib, catalog, taste, WithClock(clock.now))
	return &environment{library: lib, catalog: catalog, taste: taste, clock: clock, service: service}
}

func (environment *environment) follow(t *testing.T, artistID string) {
	t.Helper()
	err := environment.library.Save(t.Context(), music.Item{Kind: music.ItemKindArtist, ID: artistID, Title: "Followed " + artistID})
	if err != nil {
		t.Fatal(err)
	}
}

func (environment *environment) love(artistID string, affinity float64) {
	environment.taste.profile.Artists[artistID] = affinity
	environment.taste.profile.ArtistNames[artistID] = "Loved " + artistID
}

func albumCard(id, title, subtitle string) music.Item {
	return music.Item{Kind: music.ItemKindAlbum, ID: id, Title: title, Subtitle: subtitle}
}

func artistPage(name string, shelves ...music.Shelf) music.ArtistPage {
	return music.ArtistPage{Name: name, Shelves: shelves}
}

func titles(releases []library.Release) []string {
	found := []string{}
	for _, release := range releases {
		found = append(found, release.Title)
	}
	return found
}

func TestRefreshReadsAlbumsAndSinglesOfFollowedArtists(t *testing.T) {
	environment := newEnvironment(t)
	environment.follow(t, "UC1")
	environment.catalog.pages["UC1"] = artistPage("One",
		music.Shelf{Title: "Albums", Items: []music.Item{albumCard("MPREb_a", "Album A", "2026")}},
		music.Shelf{Title: "Singles & EPs", Items: []music.Item{albumCard("MPREb_s", "Single S", "Single • 2026")}},
		music.Shelf{Title: "Videos", Items: []music.Item{albumCard("MPREb_v", "Not a release", "2026")}},
	)

	added, err := environment.service.Refresh(t.Context())
	if err != nil {
		t.Fatal(err)
	}
	if len(added) != 2 {
		t.Fatalf("added = %v, want the album and the single", titles(added))
	}
	kinds := map[string]string{}
	for _, release := range added {
		kinds[release.Title] = release.Kind
		if release.ArtistID != "UC1" || release.ArtistName != "One" || release.Year != 2026 {
			t.Errorf("release = %+v", release)
		}
	}
	if kinds["Album A"] != library.ReleaseAlbum || kinds["Single S"] != library.ReleaseSingle {
		t.Errorf("kinds = %v", kinds)
	}
}

func TestRefreshReturnsOnlyReleasesNewToTheLibrary(t *testing.T) {
	environment := newEnvironment(t)
	environment.follow(t, "UC1")
	environment.catalog.pages["UC1"] = artistPage("One",
		music.Shelf{Title: "Albums", Items: []music.Item{albumCard("MPREb_a", "Album A", "2026")}})
	_, err := environment.service.Refresh(t.Context())
	if err != nil {
		t.Fatal(err)
	}

	environment.clock.advance(12 * time.Hour)
	environment.catalog.pages["UC1"] = artistPage("One", music.Shelf{Title: "Albums", Items: []music.Item{
		albumCard("MPREb_b", "Album B", "2026"), albumCard("MPREb_a", "Album A", "2026"),
	}})
	added, err := environment.service.Refresh(t.Context())
	if err != nil {
		t.Fatal(err)
	}
	if len(added) != 1 || added[0].Title != "Album B" {
		t.Fatalf("added = %v, want only Album B", titles(added))
	}
}

func TestListShowsTheLastSixtyDaysAndNothingFromOlderYears(t *testing.T) {
	environment := newEnvironment(t)
	environment.follow(t, "UC1")
	environment.catalog.pages["UC1"] = artistPage("One", music.Shelf{Title: "Albums", Items: []music.Item{
		albumCard("MPREb_new", "Recent", "2026"), albumCard("MPREb_old", "Back catalogue", "2014"),
	}})
	_, err := environment.service.Refresh(t.Context())
	if err != nil {
		t.Fatal(err)
	}

	listed, err := environment.service.List(t.Context())
	if err != nil || len(listed) != 1 || listed[0].Title != "Recent" {
		t.Fatalf("list = %v, %v, want only Recent", titles(listed), err)
	}

	environment.clock.advance(61 * 24 * time.Hour)
	listed, err = environment.service.List(t.Context())
	if err != nil || len(listed) != 0 {
		t.Fatalf("list after 61 days = %v, %v, want none", titles(listed), err)
	}
}

func TestRefreshWatchesStronglyLovedArtistsToo(t *testing.T) {
	environment := newEnvironment(t)
	environment.love("UC2", 0.9)
	environment.love("UC3", 0.1)
	environment.catalog.pages["UC2"] = artistPage("Two", music.Shelf{Title: "Albums", Items: []music.Item{albumCard("MPREb_2", "Two", "2026")}})
	environment.catalog.pages["UC3"] = artistPage("Three", music.Shelf{Title: "Albums", Items: []music.Item{albumCard("MPREb_3", "Three", "2026")}})

	added, err := environment.service.Refresh(t.Context())
	if err != nil || len(added) != 1 || added[0].Title != "Two" {
		t.Fatalf("added = %v, %v, want only the loved artist's album", titles(added), err)
	}
	if environment.catalog.calls["UC3"] != 0 {
		t.Error("a weakly liked artist was read")
	}
}

func TestRefreshLimitsLovedArtistsAndSkipsBlockedOnes(t *testing.T) {
	environment := newEnvironment(t)
	for index := range maximumLovedArtists + 5 {
		environment.love("UC"+string(rune('A'+index)), 0.9-float64(index)*0.01)
	}
	environment.taste.profile.BlockedArtists["UCA"] = true

	_, err := environment.service.Refresh(t.Context())
	if err != nil {
		t.Fatal(err)
	}
	if environment.catalog.calls["UCA"] != 0 {
		t.Error("a blocked artist was read")
	}
	if len(environment.catalog.calls) != maximumLovedArtists {
		t.Errorf("read %d artists, want %d", len(environment.catalog.calls), maximumLovedArtists)
	}
}

func TestRefreshSkipsFailingArtistsButFailsWhenAllFail(t *testing.T) {
	environment := newEnvironment(t)
	environment.follow(t, "UC1")
	environment.follow(t, "UC2")
	environment.catalog.pages["UC2"] = artistPage("Two", music.Shelf{Title: "Albums", Items: []music.Item{albumCard("MPREb_2", "Two", "2026")}})
	environment.catalog.failing["UC1"] = true

	added, err := environment.service.Refresh(t.Context())
	if err != nil || len(added) != 1 {
		t.Fatalf("added = %v, %v, want the working artist's album", titles(added), err)
	}

	environment.catalog.failing["UC2"] = true
	environment.clock.advance(12 * time.Hour)
	_, err = environment.service.Refresh(t.Context())
	if !errors.Is(err, ErrNoArtistReachable) {
		t.Fatalf("error = %v, want ErrNoArtistReachable", err)
	}
}

func TestArtistPagesAreCached(t *testing.T) {
	environment := newEnvironment(t)
	environment.follow(t, "UC1")
	environment.catalog.pages["UC1"] = artistPage("One")

	for range 2 {
		_, err := environment.service.Refresh(t.Context())
		if err != nil {
			t.Fatal(err)
		}
	}
	if environment.catalog.calls["UC1"] != 1 {
		t.Fatalf("catalog calls = %d, want 1 inside the cache time", environment.catalog.calls["UC1"])
	}

	environment.clock.advance(pageCacheTTL + time.Minute)
	_, err := environment.service.Refresh(t.Context())
	if err != nil || environment.catalog.calls["UC1"] != 2 {
		t.Fatalf("calls after expiry = %d, %v, want 2", environment.catalog.calls["UC1"], err)
	}
}

func TestSeenAndAnnouncements(t *testing.T) {
	environment := newEnvironment(t)
	environment.follow(t, "UC1")
	environment.catalog.pages["UC1"] = artistPage("One", music.Shelf{Title: "Albums", Items: []music.Item{
		albumCard("MPREb_a", "A", "2026"), albumCard("MPREb_b", "B", "2026"),
	}})
	_, err := environment.service.Refresh(t.Context())
	if err != nil {
		t.Fatal(err)
	}

	err = environment.service.MarkSeen(t.Context(), []string{"MPREb_a"})
	if err != nil {
		t.Fatal(err)
	}
	count, err := environment.service.UnseenCount(t.Context())
	if err != nil || count != 1 {
		t.Fatalf("unseen = %d, %v, want 1", count, err)
	}
	announced, err := environment.service.TakeAnnouncements(t.Context())
	if err != nil || len(announced) != 1 || announced[0].Title != "B" {
		t.Fatalf("announced = %v, %v, want only B", titles(announced), err)
	}
	announced, err = environment.service.TakeAnnouncements(t.Context())
	if err != nil || len(announced) != 0 {
		t.Fatalf("announced again = %v, %v, want none", titles(announced), err)
	}
}

func TestParseYear(t *testing.T) {
	cases := map[string]int{"2024": 2024, "Single • 2024": 2024, "EP • 1999": 1999, "": 0, "Single": 0, "12345": 0}
	for subtitle, want := range cases {
		if got := parseYear(subtitle); got != want {
			t.Errorf("parseYear(%q) = %d, want %d", subtitle, got, want)
		}
	}
}
