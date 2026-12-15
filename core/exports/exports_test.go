package exports

import (
	"archive/zip"
	"bytes"
	"errors"
	"os"
	"path/filepath"
	"testing"
	"time"
)

func TestParseAppleMusicFolder(t *testing.T) {
	collection, err := ParseAppleMusic(filepath.Join("testdata", "applemusic"))
	if err != nil {
		t.Fatalf("parse: %v", err)
	}
	library := collection.Library
	if len(library.LikedTracks) != 2 || library.LikedTracks[0].Title != "Hold Up" || library.LikedTracks[0].Artists[0] != "Beyoncé" {
		t.Errorf("likes = %+v, want the two loved songs and not the dislike", library.LikedTracks)
	}
	if len(library.Playlists) != 3 {
		t.Fatalf("playlists = %d, want the library plus two with songs", len(library.Playlists))
	}
	assertApplePlaylists(t, collection)
	assertAppleHistory(t, collection)
}

func assertApplePlaylists(t *testing.T, collection Collection) {
	t.Helper()
	playlists := collection.Library.Playlists
	if playlists[0].Key != "applemusic:library" || len(playlists[0].Tracks) != 2 {
		t.Errorf("library playlist = %+v, want 2 tracks without the playlist-only one", playlists[0])
	}
	roadTrip := playlists[1]
	if roadTrip.Key != "applemusic:playlist:77" || roadTrip.Name != "Road Trip" || roadTrip.Description != "Windows down" {
		t.Errorf("road trip = %+v", roadTrip)
	}
	if len(roadTrip.Tracks) != 3 || roadTrip.Tracks[0].Title != "Redbone" || roadTrip.Tracks[1].Title != "Midnight City" {
		t.Errorf("road trip tracks = %+v, want in playlist order and the unknown identifier dropped", roadTrip.Tracks)
	}
	if playlists[2].Name != "Objects" || len(playlists[2].Tracks) != 1 || playlists[2].Tracks[0].Title != "Redbone" {
		t.Errorf("objects playlist = %+v, want the Apple Music identifier resolved", playlists[2])
	}
	if roadTrip.Tracks[1].DurationMillis != 243000 {
		t.Errorf("duration = %d", roadTrip.Tracks[1].DurationMillis)
	}
}

func assertAppleHistory(t *testing.T, collection Collection) {
	t.Helper()
	if len(collection.Plays) != 4 {
		t.Fatalf("plays = %d, want 3 of Midnight City and 1 of Redbone", len(collection.Plays))
	}
	first := collection.Plays[0]
	if first.Track.Title != "Midnight City" || first.PlayedAt.Format(time.RFC3339) != "2024-01-31T12:00:00Z" || first.Seconds != 243 {
		t.Errorf("first play = %+v", first)
	}
	if !collection.Plays[1].PlayedAt.After(first.PlayedAt) {
		t.Error("plays of one day should follow each other")
	}
	if collection.Plays[3].Track.Title != "Redbone" || collection.Plays[3].Seconds != 180 {
		t.Errorf("last play = %+v, want the default length", collection.Plays[3])
	}
}

func TestParseAppleMusicNestedZip(t *testing.T) {
	inner := zipOf(t, map[string][]byte{
		"Apple_Media_Services/Apple Music Activity/Apple Music Likes and Dislikes.csv": readTestdata(t, "applemusic", "Apple Music Likes and Dislikes.csv"),
	})
	outer := zipOf(t, map[string][]byte{"Apple Media Services information/Apple_Media_Services.zip": inner})
	path := filepath.Join(t.TempDir(), "export.zip")
	writeFile(t, path, outer)
	collection, err := ParseAppleMusic(path)
	if err != nil {
		t.Fatalf("parse: %v", err)
	}
	if len(collection.Library.LikedTracks) != 2 {
		t.Errorf("likes = %d", len(collection.Library.LikedTracks))
	}
}

func TestParseAppleMusicWithoutKnownFiles(t *testing.T) {
	path := filepath.Join(t.TempDir(), "notes.txt")
	writeFile(t, path, []byte("nothing here"))
	_, err := ParseAppleMusic(path)
	if !errors.Is(err, ErrNoData) {
		t.Errorf("err = %v, want ErrNoData", err)
	}
}

func TestAppleLikesWithoutPreferenceColumnTakesNothing(t *testing.T) {
	likes := parseAppleLikes([]byte("Item Description,Item Type\nA - B,SONG\n"))
	if len(likes) != 0 {
		t.Errorf("likes = %+v, want none when loved cannot be told from disliked", likes)
	}
}

func TestParseScrobblesGhan(t *testing.T) {
	collection, err := ParseScrobbles(filepath.Join("testdata", "lastfm", "scrobbles-ghan.csv"))
	if err != nil {
		t.Fatalf("parse: %v", err)
	}
	if len(collection.Plays) != 3 {
		t.Fatalf("plays = %+v, want 3 (no placeholder date, no now-playing row)", collection.Plays)
	}
	if collection.Plays[0].PlayedAt.Unix() != 1706500000 || collection.Plays[2].PlayedAt.Unix() != 1706700000 {
		t.Errorf("plays are not oldest first: %+v", collection.Plays)
	}
	track := collection.Plays[2].Track
	if track.Title != "Midnight City" || track.Artists[0] != "M83" || track.Album != "Hurry Up, We're Dreaming" {
		t.Errorf("track = %+v", track)
	}
}

func TestParseScrobblesHeaderless(t *testing.T) {
	collection, err := ParseScrobbles(filepath.Join("testdata", "lastfm", "scrobbles-headerless.csv"))
	if err != nil {
		t.Fatalf("parse: %v", err)
	}
	if len(collection.Plays) != 2 || collection.Plays[0].Track.Title != "Kerala" {
		t.Fatalf("plays = %+v, want Kerala then Midnight City", collection.Plays)
	}
	if collection.Plays[1].PlayedAt.Format(time.RFC3339) != "2024-01-31T11:20:00Z" {
		t.Errorf("time = %v", collection.Plays[1].PlayedAt)
	}
}

func TestParseScrobblesFolderReadsEveryCSV(t *testing.T) {
	collection, err := ParseScrobbles(filepath.Join("testdata", "lastfm"))
	if err != nil {
		t.Fatalf("parse: %v", err)
	}
	if len(collection.Plays) != 5 {
		t.Errorf("plays = %d, want 3 + 2", len(collection.Plays))
	}
}

func TestParseDeezerWorkbook(t *testing.T) {
	path := filepath.Join(t.TempDir(), "deezer-data_1.xlsx")
	writeFile(t, path, deezerWorkbook(t))
	collection, err := ParseDeezer(path)
	if err != nil {
		t.Fatalf("parse: %v", err)
	}
	library := collection.Library
	if len(library.LikedTracks) != 2 || library.LikedTracks[0].Title != "Glory Box" || library.LikedTracks[0].Artists[0] != "Portishead" {
		t.Errorf("liked = %+v", library.LikedTracks)
	}
	if len(library.Albums) != 1 || library.Albums[0].Title != "Discovery" || library.Albums[0].Artist != "Daft Punk" {
		t.Errorf("albums = %+v", library.Albums)
	}
	if len(library.Artists) != 1 || library.Artists[0].Name != "Portishead" {
		t.Errorf("artists = %+v", library.Artists)
	}
	assertDeezerPlaylists(t, collection)
	assertDeezerHistory(t, collection)
}

func assertDeezerPlaylists(t *testing.T, collection Collection) {
	t.Helper()
	playlists := collection.Library.Playlists
	if len(playlists) != 2 {
		t.Fatalf("playlists = %+v, want the two playlists called Evening kept apart", playlists)
	}
	if playlists[0].Key != "deezer:playlist:1" || len(playlists[0].Tracks) != 2 || playlists[0].Tracks[1].Title != "Glory Box" {
		t.Errorf("first playlist = %+v, want its rows gathered although another playlist's row sits between", playlists[0])
	}
	if playlists[1].Key != "deezer:playlist:2" || len(playlists[1].Tracks) != 1 {
		t.Errorf("second playlist = %+v", playlists[1])
	}
}

func assertDeezerHistory(t *testing.T, collection Collection) {
	t.Helper()
	if len(collection.Plays) != 2 {
		t.Fatalf("plays = %+v", collection.Plays)
	}
	if collection.Plays[0].PlayedAt.Format(time.RFC3339) != "2024-10-24T23:00:00Z" || collection.Plays[0].Seconds != 215 {
		t.Errorf("first play = %+v", collection.Plays[0])
	}
	if collection.Plays[1].Seconds != 0 {
		t.Errorf("a listening time of -1 should read as unknown, got %d", collection.Plays[1].Seconds)
	}
}

func TestParseDeezerRejectsOtherFiles(t *testing.T) {
	path := filepath.Join(t.TempDir(), "deezer-data_1.xlsx")
	writeFile(t, path, []byte("not a workbook"))
	_, err := ParseDeezer(path)
	if !errors.Is(err, errNotWorkbook) {
		t.Errorf("err = %v, want errNotWorkbook", err)
	}
}

func TestParseDeezerWithoutKnownSheets(t *testing.T) {
	path := filepath.Join(t.TempDir(), "deezer-data_2.xlsx")
	writeFile(t, path, workbookOf(t, []testSheet{{name: "1_creationData", rows: [][]string{{"Email"}, {"someone@example.com"}}}}))
	_, err := ParseDeezer(path)
	if !errors.Is(err, ErrNoData) {
		t.Errorf("err = %v, want ErrNoData", err)
	}
}

func readTestdata(t *testing.T, parts ...string) []byte {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(append([]string{"testdata"}, parts...)...))
	if err != nil {
		t.Fatalf("read testdata: %v", err)
	}
	return data
}

func writeFile(t *testing.T, path string, data []byte) {
	t.Helper()
	err := os.WriteFile(path, data, 0o600)
	if err != nil {
		t.Fatalf("write %s: %v", path, err)
	}
}

func zipOf(t *testing.T, files map[string][]byte) []byte {
	t.Helper()
	var buffer bytes.Buffer
	writer := zip.NewWriter(&buffer)
	for name, data := range files {
		entry, err := writer.Create(name)
		if err != nil {
			t.Fatalf("create %s: %v", name, err)
		}
		_, err = entry.Write(data)
		if err != nil {
			t.Fatalf("write %s: %v", name, err)
		}
	}
	err := writer.Close()
	if err != nil {
		t.Fatalf("close zip: %v", err)
	}
	return buffer.Bytes()
}
