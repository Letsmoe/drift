package library

import (
	"slices"
	"testing"
	"time"

	"github.com/letsmoe/drift/core/music"
)

func TestMostPlayedSongsRanksByListeningTimeInTheWindow(t *testing.T) {
	library, clock := openTestLibrary(t)
	ctx := t.Context()
	recapPlay(t, library, clock, recapDate(3, 10), testTrack("short"), music.ItemKindSong, 30)
	recapPlay(t, library, clock, recapDate(3, 11), testTrack("long"), music.ItemKindSong, 200)
	recapPlay(t, library, clock, recapDate(3, 12), testTrack("episode"), music.ItemKindEpisode, 900)
	recapPlay(t, library, clock, recapDate(1, 10), testTrack("outside"), music.ItemKindSong, 500)

	tracks, err := library.MostPlayedSongs(ctx, recapDate(2, 0), recapDate(10, 0), 10)
	if err != nil {
		t.Fatal(err)
	}
	if !slices.Equal(videoIDsOf(tracks), []string{"long", "short"}) {
		t.Errorf("most played = %v, want long then short", videoIDsOf(tracks))
	}

	tracks, err = library.MostPlayedSongs(ctx, recapDate(2, 0), recapDate(10, 0), 1)
	if err != nil {
		t.Fatal(err)
	}
	if !slices.Equal(videoIDsOf(tracks), []string{"long"}) {
		t.Errorf("limited most played = %v, want long", videoIDsOf(tracks))
	}

	tracks, err = library.MostPlayedSongs(ctx, recapDate(2, 0), recapDate(10, 0), 0)
	if err != nil || len(tracks) != 0 {
		t.Errorf("no limit gave %v (err %v), want nothing", videoIDsOf(tracks), err)
	}
}

func TestLikedTracksSinceLeavesOutOlderLikesAndDislikes(t *testing.T) {
	library, clock := openTestLibrary(t)
	ctx := t.Context()
	start := clock.current
	setRatingAt := func(videoID string, rating Rating) {
		err := library.SetRating(ctx, testTrack(videoID), music.ItemKindSong, rating)
		if err != nil {
			t.Fatal(err)
		}
		clock.advance(24 * time.Hour)
	}
	setRatingAt("old", RatingLike)
	setRatingAt("hated", RatingDislike)
	setRatingAt("recent", RatingLike)
	setRatingAt("newest", RatingLike)

	tracks, err := library.LikedTracksSince(ctx, start.Add(48*time.Hour))
	if err != nil {
		t.Fatal(err)
	}

	if !slices.Equal(videoIDsOf(tracks), []string{"newest", "recent"}) {
		t.Errorf("recent likes = %v, want newest then recent", videoIDsOf(tracks))
	}
}
