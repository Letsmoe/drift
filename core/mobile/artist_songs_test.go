package mobile

import (
	"context"
	"errors"
	"fmt"
	"testing"

	"github.com/letsmoe/drift/core/music"
)

// artistSongsFake serves one artist whose songs playlist has two pages.
type artistSongsFake struct {
	page          music.ArtistPage
	firstPage     []music.Track
	secondPage    []music.Track
	continuations int
	secondFails   bool
}

func (fake *artistSongsFake) Artist(context.Context, string) (music.ArtistPage, error) {
	return fake.page, nil
}

func (fake *artistSongsFake) Playlist(_ context.Context, browseID string) (music.PlaylistPage, error) {
	if browseID != fake.page.SongsPlaylistID {
		return music.PlaylistPage{}, fmt.Errorf("unexpected playlist %q", browseID)
	}
	return music.PlaylistPage{Tracks: fake.firstPage, Continuation: "second"}, nil
}

func (fake *artistSongsFake) PlaylistContinuation(_ context.Context, token string) (music.PlaylistTracks, error) {
	fake.continuations++
	if fake.secondFails {
		return music.PlaylistTracks{}, errors.New("offline")
	}
	if token == "second" {
		return music.PlaylistTracks{Tracks: fake.secondPage, Continuation: "third"}, nil
	}
	return music.PlaylistTracks{Tracks: []music.Track{{VideoID: "last", Title: "Last"}}}, nil
}

func newArtistSongsFake() *artistSongsFake {
	return &artistSongsFake{
		page: music.ArtistPage{
			ID:              "UCartist",
			SongsPlaylistID: "OLAKsongs",
			TopSongs:        []music.Track{{VideoID: "top", Title: "Top"}},
		},
		firstPage: []music.Track{
			{VideoID: "a", Title: "A", Artists: []music.Artist{{ID: "UCartist", Name: "Artist"}}},
			{VideoID: "b", Title: "B", Artists: []music.Artist{{ID: "UCartist", Name: "Artist"}}},
		},
		secondPage: []music.Track{
			{VideoID: "b", Title: "B again"},
			{VideoID: "c", Title: "C"},
		},
	}
}

func videoIDsOf(tracks []music.Track) []string {
	videoIDs := []string{}
	for _, track := range tracks {
		videoIDs = append(videoIDs, track.VideoID)
	}
	return videoIDs
}

func TestArtistSongsReadsEveryPageOfTheSongsPlaylist(t *testing.T) {
	core, _ := openTestCore(t)
	fake := newArtistSongsFake()
	core.artistCatalog = fake

	encoded, err := core.ArtistSongs("UCartist")
	if err != nil {
		t.Fatal(err)
	}

	got := videoIDsOf(decodeInto[[]music.Track](t, encoded))
	want := []string{"a", "b", "c", "last"}
	if fmt.Sprint(got) != fmt.Sprint(want) {
		t.Errorf("songs = %v, want %v (no repeats, every page)", got, want)
	}
}

func TestArtistSongsLeavesOutDislikedAndHiddenSongs(t *testing.T) {
	core, _ := openTestCore(t)
	core.artistCatalog = newArtistSongsFake()
	if err := core.SetRating(`{"videoId":"a","title":"A"}`, "song", -1); err != nil {
		t.Fatal(err)
	}
	if err := core.HideSong(`{"videoId":"c","title":"C"}`); err != nil {
		t.Fatal(err)
	}

	encoded, err := core.ArtistSongs("UCartist")
	if err != nil {
		t.Fatal(err)
	}

	got := videoIDsOf(decodeInto[[]music.Track](t, encoded))
	if fmt.Sprint(got) != fmt.Sprint([]string{"b", "last"}) {
		t.Errorf("songs = %v, want the disliked A and the hidden C gone", got)
	}
}

func TestArtistSongsFallsBackToTheTopSongs(t *testing.T) {
	core, _ := openTestCore(t)
	fake := newArtistSongsFake()
	fake.page.SongsPlaylistID = ""
	core.artistCatalog = fake

	encoded, err := core.ArtistSongs("UCartist")
	if err != nil {
		t.Fatal(err)
	}

	got := videoIDsOf(decodeInto[[]music.Track](t, encoded))
	if fmt.Sprint(got) != fmt.Sprint([]string{"top"}) {
		t.Errorf("songs = %v, want the top songs", got)
	}
}

func TestArtistSongsKeepsWhatWasReadWhenAContinuationFails(t *testing.T) {
	core, _ := openTestCore(t)
	fake := newArtistSongsFake()
	fake.secondFails = true
	core.artistCatalog = fake

	encoded, err := core.ArtistSongs("UCartist")
	if err != nil {
		t.Fatal(err)
	}

	got := videoIDsOf(decodeInto[[]music.Track](t, encoded))
	if fmt.Sprint(got) != fmt.Sprint([]string{"a", "b"}) {
		t.Errorf("songs = %v, want the first page", got)
	}
}

func TestArtistSongsStopsAtTheLimit(t *testing.T) {
	collector := newTrackCollector(3)
	collector.add([]music.Track{{VideoID: "1"}, {VideoID: "2"}})
	collector.add([]music.Track{{VideoID: "3"}, {VideoID: "4"}})

	if got := videoIDsOf(collector.tracks); fmt.Sprint(got) != fmt.Sprint([]string{"1", "2", "3"}) || !collector.full() {
		t.Errorf("collected = %v, full = %v", got, collector.full())
	}
}
