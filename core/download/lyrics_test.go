package download

import (
	"context"
	"errors"
	"sync"
	"testing"

	"github.com/letsmoe/drift/core/lyrics"
	"github.com/letsmoe/drift/core/music"
)

// fakeYouTubeLyrics answers lyrics for every video until it is switched offline.
type fakeYouTubeLyrics struct {
	mutex   sync.Mutex
	offline bool
	asked   []string
}

func (source *fakeYouTubeLyrics) Lyrics(_ context.Context, videoID string) (music.Lyrics, bool, error) {
	source.mutex.Lock()
	defer source.mutex.Unlock()
	source.asked = append(source.asked, videoID)
	if source.offline {
		return music.Lyrics{}, false, errors.New("offline")
	}
	lines := []music.LyricLine{{Text: "line of " + videoID, StartMs: 1000}}
	return music.Lyrics{Lines: lines, Source: "YouTube", Synced: true}, true, nil
}

func (source *fakeYouTubeLyrics) goOffline() {
	source.mutex.Lock()
	defer source.mutex.Unlock()
	source.offline = true
}

func (source *fakeYouTubeLyrics) askedFor() []string {
	source.mutex.Lock()
	defer source.mutex.Unlock()
	return append([]string{}, source.asked...)
}

func TestDownloadKeepsTheLyricsForOfflineUse(t *testing.T) {
	fixture := newFixture(t)
	youtube := &fakeYouTubeLyrics{}
	service := lyrics.New(youtube, nil, nil)
	service.UseStore(fixture.library)
	manager := fixture.startManager(WithLyrics(service))

	err := manager.DownloadTracks(t.Context(), []music.Track{fixture.track("abc")}, music.ItemKindSong)
	if err != nil {
		t.Fatal(err)
	}
	waitForState(t, manager, "abc", StateDone)

	// A month later the lookup has expired, but the video is downloaded and YouTube unreachable.
	_, err = fixture.library.DB().ExecContext(t.Context(), `UPDATE lyrics SET expires_at = '2000-01-01T00:00:00.000Z'`)
	if err != nil {
		t.Fatal(err)
	}
	youtube.goOffline()
	got, found, err := service.Lyrics(t.Context(), fixture.track("abc"), lyrics.Options{})
	if err != nil || !found {
		t.Fatalf("found %v, err %v", found, err)
	}
	if got.Lines[0].Text != "line of abc" || !got.Synced {
		t.Errorf("lyrics = %+v", got)
	}
	if asked := youtube.askedFor(); len(asked) != 1 {
		t.Errorf("YouTube was asked %v, want only the download's lookup", asked)
	}
}

func TestDownloadWithoutLyricsStillFinishes(t *testing.T) {
	fixture := newFixture(t)
	youtube := &fakeYouTubeLyrics{}
	youtube.goOffline()
	service := lyrics.New(youtube, nil, nil)
	service.UseStore(fixture.library)
	manager := fixture.startManager(WithLyrics(service))

	err := manager.DownloadTracks(t.Context(), []music.Track{fixture.track("abc")}, music.ItemKindSong)
	if err != nil {
		t.Fatal(err)
	}
	waitForState(t, manager, "abc", StateDone)
}

func TestEpisodeDownloadsAskNoLyrics(t *testing.T) {
	fixture := newFixture(t)
	youtube := &fakeYouTubeLyrics{}
	service := lyrics.New(youtube, nil, nil)
	service.UseStore(fixture.library)
	manager := fixture.startManager(WithLyrics(service))

	err := manager.DownloadTracks(t.Context(), []music.Track{fixture.track("episode")}, music.ItemKindEpisode)
	if err != nil {
		t.Fatal(err)
	}
	waitForState(t, manager, "episode", StateDone)

	if asked := youtube.askedFor(); len(asked) != 0 {
		t.Errorf("YouTube was asked for lyrics of an episode: %v", asked)
	}
}
