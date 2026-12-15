package library

import (
	"context"
	"testing"

	"github.com/letsmoe/drift/core/music"
)

func localCoverTrack(videoID string) music.Track {
	track := testTrack(videoID)
	track.Thumbnails = []music.Thumbnail{{URL: "http://127.0.0.1:43399/cover/" + videoID}}
	return track
}

func storedThumbnails(t *testing.T, library *Library, videoID string) []music.Thumbnail {
	t.Helper()
	tracks, err := library.Tracks(context.Background(), []string{videoID})
	if err != nil {
		t.Fatal(err)
	}
	return tracks[videoID].Thumbnails
}

func TestSaveTracksNeverStoresALoopbackCover(t *testing.T) {
	library, _ := openTestLibrary(t)
	ctx := context.Background()

	err := library.SaveTracks(ctx, []music.Track{localCoverTrack("fresh")}, music.ItemKindSong)
	if err != nil {
		t.Fatal(err)
	}

	var raw string
	err = library.db.QueryRowContext(ctx, `SELECT thumbnails FROM track WHERE video_id = 'fresh'`).Scan(&raw)
	if err != nil {
		t.Fatal(err)
	}
	if raw != `[{"url":"https://i.ytimg.com/vi/fresh/hqdefault.jpg","width":480,"height":360}]` {
		t.Fatalf("stored thumbnails = %s", raw)
	}
}

func TestSaveTracksKeepsKnownThumbnailsWhenOnlyALoopbackCoverComesIn(t *testing.T) {
	library, _ := openTestLibrary(t)
	ctx := context.Background()
	err := library.SaveTracks(ctx, []music.Track{testTrack("known")}, music.ItemKindSong)
	if err != nil {
		t.Fatal(err)
	}

	err = library.SaveTracks(ctx, []music.Track{localCoverTrack("known")}, music.ItemKindSong)
	if err != nil {
		t.Fatal(err)
	}

	thumbnails := storedThumbnails(t, library, "known")
	if len(thumbnails) != 1 || thumbnails[0].URL != "https://img/known" {
		t.Fatalf("thumbnails = %v", thumbnails)
	}
}

func TestReadingATrackRepairsALoopbackCoverStoredByAnEarlierVersion(t *testing.T) {
	library, _ := openTestLibrary(t)
	ctx := context.Background()
	err := library.SaveTracks(ctx, []music.Track{testTrack("old")}, music.ItemKindSong)
	if err != nil {
		t.Fatal(err)
	}
	_, err = library.db.ExecContext(ctx, `UPDATE track SET thumbnails = ? WHERE video_id = 'old'`,
		`[{"url":"http://127.0.0.1:43399/cover/old","width":0,"height":0}]`)
	if err != nil {
		t.Fatal(err)
	}

	thumbnails := storedThumbnails(t, library, "old")

	if len(thumbnails) != 1 || thumbnails[0].URL != "https://i.ytimg.com/vi/old/hqdefault.jpg" {
		t.Fatalf("thumbnails = %v", thumbnails)
	}
}

func TestPlaylistCoverRepairsALoopbackCoverStoredByAnEarlierVersion(t *testing.T) {
	library, _ := openTestLibrary(t)
	ctx := context.Background()
	playlist, err := library.CreatePlaylist(ctx, "Mine")
	if err != nil {
		t.Fatal(err)
	}
	err = library.AddToPlaylist(ctx, playlist.ID, []music.Track{testTrack("first")})
	if err != nil {
		t.Fatal(err)
	}
	_, err = library.db.ExecContext(ctx, `UPDATE track SET thumbnails = ? WHERE video_id = 'first'`,
		`[{"url":"http://127.0.0.1:43399/cover/first"}]`)
	if err != nil {
		t.Fatal(err)
	}

	summaries, err := library.Playlists(ctx)
	if err != nil {
		t.Fatal(err)
	}

	if len(summaries) != 1 || len(summaries[0].Thumbnails) != 1 ||
		summaries[0].Thumbnails[0].URL != "https://i.ytimg.com/vi/first/hqdefault.jpg" {
		t.Fatalf("summaries = %+v", summaries)
	}
}
