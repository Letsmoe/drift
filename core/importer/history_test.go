package importer

import (
	"context"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"testing"
	"time"

	"github.com/letsmoe/drift/core/exports"
	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/spotify"
)

var (
	appleSource  = Source{Kind: SourceAppleMusic, Location: filepath.Join("..", "exports", "testdata", "applemusic")}
	lastFMSource = Source{Kind: SourceLastFM, Location: filepath.Join("..", "exports", "testdata", "lastfm", "scrobbles-ghan.csv")}
)

func countPlays(t *testing.T, lib *library.Library, origin string) int {
	t.Helper()
	var total int
	err := lib.DB().QueryRowContext(context.Background(), `SELECT COUNT(*) FROM play WHERE origin = ?`, origin).Scan(&total)
	if err != nil {
		t.Fatalf("count plays: %v", err)
	}
	return total
}

func TestPreviewCountsHistory(t *testing.T) {
	importer, _ := newTestImporter(t, &fakeCatalog{})
	summary, err := importer.Preview(context.Background(), lastFMSource)
	if err != nil {
		t.Fatalf("preview: %v", err)
	}
	if summary.Plays != 3 || summary.PlayTracks != 2 || summary.Liked != 0 || len(summary.Playlists) != 0 {
		t.Errorf("summary = %+v, want 3 listens of 2 songs and no library", summary)
	}
}

func TestLastFMImportWritesPlaysWithTheirTimes(t *testing.T) {
	catalog := &fakeCatalog{}
	importer, lib := newTestImporter(t, catalog)
	result, err := importer.Run(context.Background(), lastFMSource, Options{Plays: true}, nil)
	if err != nil {
		t.Fatalf("run: %v", err)
	}
	if result.Plays.Matched != 2 || result.PlayCount != 3 {
		t.Fatalf("result = %+v, want 2 songs and 3 listens", result)
	}
	if countPlays(t, lib, "import:lastfm") != 3 || countPlays(t, lib, "") != 0 {
		t.Error("plays should carry the import origin and leave the install's own history alone")
	}
	recent, err := lib.RecentTracks(context.Background(), 5)
	if err != nil || len(recent) != 2 || recent[0].Title != "Midnight City" {
		t.Errorf("recent = %+v, %v; want Midnight City played last", recent, err)
	}
	var startedAt string
	err = lib.DB().QueryRowContext(context.Background(), `SELECT MAX(started_at) FROM play`).Scan(&startedAt)
	if err != nil || startedAt[:10] != "2024-01-31" {
		t.Errorf("latest play = %q, %v, want the scrobble's own time", startedAt, err)
	}
}

func TestLastFMReimportAddsNothingAndSearchesNothing(t *testing.T) {
	catalog := &fakeCatalog{}
	importer, lib := newTestImporter(t, catalog)
	options := Options{Plays: true}
	_, err := importer.Run(context.Background(), lastFMSource, options, nil)
	if err != nil {
		t.Fatalf("first run: %v", err)
	}
	calls := catalog.calls.Load()
	_, err = importer.Run(context.Background(), lastFMSource, options, nil)
	if err != nil {
		t.Fatalf("second run: %v", err)
	}
	if catalog.calls.Load() != calls {
		t.Errorf("second run searched %d more times", catalog.calls.Load()-calls)
	}
	if countPlays(t, lib, "import:lastfm") != 3 {
		t.Errorf("plays after re-import = %d, want 3", countPlays(t, lib, "import:lastfm"))
	}
}

func TestPlayTrackLimitKeepsTheMostPlayedSongs(t *testing.T) {
	importer, lib := newTestImporter(t, &fakeCatalog{})
	result, err := importer.Run(context.Background(), lastFMSource, Options{Plays: true, PlayTrackLimit: 1}, nil)
	if err != nil {
		t.Fatalf("run: %v", err)
	}
	if result.Plays.Matched != 1 || result.PlayCount != 2 {
		t.Errorf("result = %+v, want only Midnight City with its 2 listens", result)
	}
	if countPlays(t, lib, "import:lastfm") != 2 {
		t.Errorf("plays = %d", countPlays(t, lib, "import:lastfm"))
	}
}

func TestMostPlayedBreaksTiesByRecency(t *testing.T) {
	tracks := []exports.Play{
		playOf("A", 10), playOf("B", 20), playOf("C", 30),
	}
	kept := mostPlayed(tracks, 2)
	if len(kept) != 2 || kept[0].Track.Title != "B" || kept[1].Track.Title != "C" {
		t.Errorf("kept = %+v, want the two most recent of three equal songs", kept)
	}
}

func playOf(title string, unixSeconds int64) exports.Play {
	return exports.Play{
		Track:    spotify.Track{Title: title, Artists: []string{"Someone"}},
		PlayedAt: time.Unix(unixSeconds, 0),
	}
}

func TestAppleMusicImportWritesLikesPlaylistsAndHistory(t *testing.T) {
	importer, lib := newTestImporter(t, &fakeCatalog{})
	summary, err := importer.Preview(context.Background(), appleSource)
	if err != nil {
		t.Fatalf("preview: %v", err)
	}
	if summary.Liked != 2 || len(summary.Playlists) != 3 || summary.Plays != 4 {
		t.Fatalf("summary = %+v", summary)
	}
	options := Options{Liked: true, Plays: true}
	for _, playlist := range summary.Playlists {
		options.Playlists = append(options.Playlists, playlist.Key)
	}
	result, err := importer.Run(context.Background(), appleSource, options, nil)
	if err != nil {
		t.Fatalf("run: %v", err)
	}
	if result.Liked.Matched != 1 || result.Liked.Unmatched != 1 {
		t.Errorf("liked = %+v, want Hold Up matched and Kerala not", result.Liked)
	}
	if len(result.Playlists) != 3 || result.PlayCount != 4 {
		t.Errorf("result = %+v", result)
	}
	if countPlays(t, lib, "import:applemusic") != 4 {
		t.Errorf("plays = %d", countPlays(t, lib, "import:applemusic"))
	}
	playlists, _ := lib.Playlists(context.Background())
	if len(playlists) != 3 {
		t.Errorf("playlists = %d", len(playlists))
	}
	_, err = importer.Run(context.Background(), appleSource, options, nil)
	if err != nil {
		t.Fatalf("second run: %v", err)
	}
	playlists, _ = lib.Playlists(context.Background())
	if len(playlists) != 3 || countPlays(t, lib, "import:applemusic") != 4 {
		t.Errorf("re-import changed %d playlists and %d plays; it should replace and skip", len(playlists), countPlays(t, lib, "import:applemusic"))
	}
}

func TestDeezerLinkImportsAPlaylist(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(writer http.ResponseWriter, _ *http.Request) {
		_, _ = writer.Write([]byte(`{"title":"Drive","description":"","nb_tracks":2,"tracks":{"data":[
			{"title":"Midnight City","duration":243,"artist":{"name":"M83"},"album":{"title":"Hurry Up"}},
			{"title":"Redbone","duration":326,"artist":{"name":"Childish Gambino"},"album":{"title":"Awaken"}}]}}`))
	}))
	t.Cleanup(server.Close)
	importer, lib := newTestImporter(t, &fakeCatalog{})
	importer.deezer = exports.NewDeezerFetcherFor(server.Client(), server.URL)
	source := Source{Kind: SourceDeezerURL, Location: "https://www.deezer.com/en/playlist/42"}
	result, err := importer.Run(context.Background(), source, Options{Playlists: []string{"deezer:playlist:42"}}, nil)
	if err != nil {
		t.Fatalf("run: %v", err)
	}
	if len(result.Playlists) != 1 || result.Playlists[0].Matched != 2 || result.Playlists[0].Name != "Drive" {
		t.Errorf("playlists = %+v", result.Playlists)
	}
	playlists, _ := lib.Playlists(context.Background())
	if len(playlists) != 1 {
		t.Errorf("local playlists = %d", len(playlists))
	}
}
