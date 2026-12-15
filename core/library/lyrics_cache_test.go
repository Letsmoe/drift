package library

import (
	"testing"
	"time"

	"github.com/letsmoe/drift/core/music"
)

var (
	plainEntry  = LyricsEntry{Found: true, Lyrics: music.Lyrics{Lines: []music.LyricLine{{Text: "hello"}}, Source: "YouTube"}}
	syncedEntry = LyricsEntry{Found: true, Lyrics: music.Lyrics{Lines: []music.LyricLine{{Text: "hello", StartMs: 900}}, Source: "YouTube", Synced: true}}
)

func TestLyricsAreRemembered(t *testing.T) {
	library, _ := openTestLibrary(t)
	ctx := t.Context()

	if err := library.StoreLyrics(ctx, "abc", false, syncedEntry); err != nil {
		t.Fatal(err)
	}
	got, found, err := library.CachedLyrics(ctx, "abc", false)
	if err != nil || !found {
		t.Fatalf("found %v, err %v", found, err)
	}
	if !got.Found || got.Lyrics.Lines[0].StartMs != 900 || !got.Lyrics.Synced {
		t.Errorf("entry = %+v", got)
	}
	_, found, _ = library.CachedLyrics(ctx, "other", false)
	if found {
		t.Error("found lyrics of another video")
	}
}

func TestMissingLyricsAreRememberedForADay(t *testing.T) {
	library, clock := openTestLibrary(t)
	ctx := t.Context()

	if err := library.StoreLyrics(ctx, "abc", false, LyricsEntry{}); err != nil {
		t.Fatal(err)
	}
	got, found, err := library.CachedLyrics(ctx, "abc", false)
	if err != nil || !found || got.Found {
		t.Fatalf("entry %+v, found %v, err %v", got, found, err)
	}
	clock.advance(25 * time.Hour)
	_, found, _ = library.CachedLyrics(ctx, "abc", false)
	if found {
		t.Error("a miss was still believed after a day")
	}
}

func TestLyricsLookedUpWithoutLRCLIBDoNotAnswerARequestWithIt(t *testing.T) {
	library, _ := openTestLibrary(t)
	ctx := t.Context()

	if err := library.StoreLyrics(ctx, "plain", false, plainEntry); err != nil {
		t.Fatal(err)
	}
	if err := library.StoreLyrics(ctx, "synced", false, syncedEntry); err != nil {
		t.Fatal(err)
	}
	_, found, _ := library.CachedLyrics(ctx, "plain", true)
	if found {
		t.Error("plain lyrics answered a request that allows LRCLIB, which might have synced ones")
	}
	_, found, _ = library.CachedLyrics(ctx, "synced", true)
	if !found {
		t.Error("synced YouTube lyrics should answer a request that allows LRCLIB")
	}
}

func TestExpiredLyricsAreGoneUnlessDownloaded(t *testing.T) {
	library, clock := openTestLibrary(t)
	ctx := t.Context()
	for _, videoID := range []string{"streamed", "downloaded"} {
		if err := library.StoreLyrics(ctx, videoID, false, plainEntry); err != nil {
			t.Fatal(err)
		}
	}
	_, err := library.DB().ExecContext(ctx, `INSERT INTO download (video_id, track, state, queued_at) VALUES ('downloaded', '{}', 'done', '')`)
	if err != nil {
		t.Fatal(err)
	}

	clock.advance(31 * 24 * time.Hour)

	_, found, _ := library.CachedLyrics(ctx, "streamed", false)
	if found {
		t.Error("expired lyrics of a streamed track were returned")
	}
	_, found, _ = library.CachedLyrics(ctx, "downloaded", false)
	if !found {
		t.Error("lyrics of a downloaded track expired")
	}
	if err := library.purgeExpiredLyrics(ctx); err != nil {
		t.Fatal(err)
	}
	var remaining int
	err = library.DB().QueryRowContext(ctx, `SELECT COUNT(*) FROM lyrics WHERE video_id = 'streamed'`).Scan(&remaining)
	if err != nil || remaining != 0 {
		t.Errorf("streamed rows after purge = %d (err %v)", remaining, err)
	}
	_, found, _ = library.StaleLyrics(ctx, "downloaded", false)
	if !found {
		t.Error("purge removed the lyrics of a downloaded track")
	}
}

func TestStaleLyricsIgnoreExpiryButNotTheLRCLIBChoice(t *testing.T) {
	library, clock := openTestLibrary(t)
	ctx := t.Context()
	lrclibEntry := LyricsEntry{Found: true, Lyrics: music.Lyrics{Lines: []music.LyricLine{{Text: "x", StartMs: 1}}, Source: "LRCLIB", Synced: true}}
	if err := library.StoreLyrics(ctx, "abc", true, lrclibEntry); err != nil {
		t.Fatal(err)
	}
	if err := library.StoreLyrics(ctx, "abc", false, plainEntry); err != nil {
		t.Fatal(err)
	}
	clock.advance(60 * 24 * time.Hour)

	got, found, err := library.StaleLyrics(ctx, "abc", true)
	if err != nil || !found || got.Lyrics.Source != "LRCLIB" {
		t.Errorf("with LRCLIB: %+v, found %v, err %v", got, found, err)
	}
	got, found, err = library.StaleLyrics(ctx, "abc", false)
	if err != nil || !found || got.Lyrics.Source != "YouTube" {
		t.Errorf("without LRCLIB: %+v, found %v, err %v", got, found, err)
	}
}
