package download

import (
	"context"
	"fmt"
	"testing"
	"time"

	"github.com/letsmoe/drift/core/innertube"
	"github.com/letsmoe/drift/core/music"
	"github.com/letsmoe/drift/core/stream"
)

// twoQualityPlayers offers a low and a high Opus format on the fake CDN, told
// apart by the q parameter of their URLs.
type twoQualityPlayers struct {
	cdnURL string
}

func (players twoQualityPlayers) Player(_ context.Context, _ innertube.Profile, videoID string) (innertube.Player, error) {
	return innertube.Player{
		ExpiresIn: time.Hour,
		Formats: []innertube.Format{
			{Itag: 249, MimeType: `audio/webm; codecs="opus"`, Bitrate: 56000, URL: fmt.Sprintf("%s/audio/%s?q=low", players.cdnURL, videoID)},
			{Itag: 251, MimeType: `audio/webm; codecs="opus"`, Bitrate: 141000, URL: fmt.Sprintf("%s/audio/%s?q=high", players.cdnURL, videoID)},
		},
	}, nil
}

func TestDownloadsKeepTheBestQualityWhileDataSaverIsOn(t *testing.T) {
	fixture := newFixture(t)
	resolver := stream.NewResolver(twoQualityPlayers{cdnURL: fixture.cdn.URL})
	resolver.SetDataSaver(true)
	manager, err := New(fixture.library, resolver, fixture.directory,
		WithBackoff(func(int) time.Duration { return time.Millisecond }),
		WithSyncInterval(time.Hour),
	)
	if err != nil {
		t.Fatal(err)
	}
	err = manager.Start(t.Context())
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(manager.Close)

	err = manager.DownloadTracks(t.Context(), []music.Track{fixture.track("abc")}, music.ItemKindSong)
	if err != nil {
		t.Fatal(err)
	}
	waitForState(t, manager, "abc", StateDone)

	for _, quality := range fixture.cdn.recordedQualities() {
		if quality != "high" {
			t.Errorf("download asked the CDN for quality %q, want only the best", quality)
		}
	}
}
