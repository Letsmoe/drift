package lyrics

import (
	"errors"
	"path/filepath"
	"testing"

	"github.com/letsmoe/drift/core/library"
)

func openStore(t *testing.T) *library.Library {
	t.Helper()
	lib, err := library.Open(t.Context(), filepath.Join(t.TempDir(), "library.db"))
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { _ = lib.Close() })
	return lib
}

func TestServiceAsksTheSourcesOncePerTrack(t *testing.T) {
	youtube := &fakeSource{lyrics: syncedLyrics, found: true}
	service := New(youtube, nil, nil)
	service.UseStore(openStore(t))

	for range 3 {
		got, found, err := service.Lyrics(t.Context(), faded, Options{})
		if err != nil || !found || !got.Synced {
			t.Fatalf("found %v, err %v, lyrics %+v", found, err, got)
		}
	}
	if youtube.calls != 1 {
		t.Errorf("YouTube was asked %d times, want 1", youtube.calls)
	}
}

func TestServiceRemembersThatATrackHasNoLyrics(t *testing.T) {
	youtube := &fakeSource{}
	service := New(youtube, nil, nil)
	service.UseStore(openStore(t))

	for range 2 {
		_, found, err := service.Lyrics(t.Context(), faded, Options{})
		if err != nil || found {
			t.Fatalf("found %v, err %v", found, err)
		}
	}
	if youtube.calls != 1 {
		t.Errorf("YouTube was asked %d times, want 1", youtube.calls)
	}
}

func TestServiceDoesNotRememberAFailure(t *testing.T) {
	youtube := &fakeSource{err: errors.New("offline")}
	service := New(youtube, nil, nil)
	service.UseStore(openStore(t))

	_, _, err := service.Lyrics(t.Context(), faded, Options{})
	if err == nil {
		t.Fatal("the failure was swallowed")
	}
	youtube.err = nil
	youtube.lyrics = plainLyrics
	youtube.found = true
	_, found, err := service.Lyrics(t.Context(), faded, Options{})
	if err != nil || !found {
		t.Errorf("found %v, err %v: the failure was remembered", found, err)
	}
}

func TestServiceAsksLRCLIBAgainWhenItBecomesAllowed(t *testing.T) {
	youtube := &fakeSource{lyrics: plainLyrics, found: true}
	lrclib := &fakeSource{lyrics: syncedLyrics, found: true}
	service := New(youtube, lrclib, nil)
	service.UseStore(openStore(t))

	got, _, _ := service.Lyrics(t.Context(), faded, Options{})
	if got.Synced || lrclib.calls != 0 {
		t.Fatalf("lyrics %+v, LRCLIB calls %d before it was allowed", got, lrclib.calls)
	}
	got, _, _ = service.Lyrics(t.Context(), faded, Options{AllowLRCLIB: true})
	if !got.Synced || lrclib.calls != 1 {
		t.Errorf("lyrics %+v, LRCLIB calls %d after it was allowed", got, lrclib.calls)
	}
	got, _, _ = service.Lyrics(t.Context(), faded, Options{})
	if got.Synced {
		t.Error("LRCLIB's lyrics came back after the user turned it off")
	}
}

func TestServiceDoesNotRememberAnAnswerWhenLRCLIBFailed(t *testing.T) {
	youtube := &fakeSource{lyrics: plainLyrics, found: true}
	lrclib := &fakeSource{err: errors.New("unreachable")}
	service := New(youtube, lrclib, nil)
	service.UseStore(openStore(t))

	if _, found, _ := service.Lyrics(t.Context(), faded, Options{AllowLRCLIB: true}); !found {
		t.Fatal("YouTube's plain lyrics were not returned")
	}
	lrclib.err = nil
	lrclib.lyrics = syncedLyrics
	lrclib.found = true
	got, _, _ := service.Lyrics(t.Context(), faded, Options{AllowLRCLIB: true})
	if !got.Synced {
		t.Error("LRCLIB was not asked again after it had failed")
	}
}

func TestServiceReturnsRememberedLyricsWhenOffline(t *testing.T) {
	store := openStore(t)
	if err := store.StoreLyrics(t.Context(), faded.VideoID, false, library.LyricsEntry{Lyrics: plainLyrics, Found: true}); err != nil {
		t.Fatal(err)
	}
	// An expired row is not served as fresh, so the sources are asked and fail.
	_, err := store.DB().ExecContext(t.Context(), `UPDATE lyrics SET expires_at = '2000-01-01T00:00:00Z'`)
	if err != nil {
		t.Fatal(err)
	}
	youtube := &fakeSource{err: errors.New("offline")}
	service := New(youtube, nil, nil)
	service.UseStore(store)

	got, found, err := service.Lyrics(t.Context(), faded, Options{})
	if err != nil || !found || len(got.Lines) != 1 {
		t.Errorf("lyrics %+v, found %v, err %v", got, found, err)
	}
	if youtube.calls != 1 {
		t.Errorf("YouTube calls = %d, want the expired row to be tried again once", youtube.calls)
	}
}
