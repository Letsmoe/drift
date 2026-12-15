package download

import (
	"context"
	"time"

	"github.com/letsmoe/drift/core/lyrics"
	"github.com/letsmoe/drift/core/music"
)

// lyricsTimeout keeps a slow lyrics source from holding a download back.
const lyricsTimeout = 10 * time.Second

// LyricsReader finds a track's lyrics; *lyrics.Service implements it. When the
// service has a store, reading is also what remembers the lyrics, and the store
// keeps those of downloaded videos for good.
type LyricsReader interface {
	Lyrics(ctx context.Context, track music.Track, options lyrics.Options) (music.Lyrics, bool, error)
}

// WithLyrics makes every downloaded song also read its lyrics, so they show offline.
func WithLyrics(reader LyricsReader) Option {
	return func(manager *Manager) { manager.lyrics = reader }
}

// SetAllowLRCLIB says whether downloads may ask lrclib.net for lyrics, mirroring the
// app's setting. Lyrics remembered with the other value are looked up again when the
// user opens them.
func (manager *Manager) SetAllowLRCLIB(allowed bool) {
	manager.mutex.Lock()
	defer manager.mutex.Unlock()
	manager.allowLRCLIB = allowed
}

func (manager *Manager) lyricsOptions() lyrics.Options {
	manager.mutex.Lock()
	defer manager.mutex.Unlock()
	return lyrics.Options{AllowLRCLIB: manager.allowLRCLIB}
}

// fetchLyricsQuietly reads the track's lyrics so the lyrics store has them. A missing
// source or a failed lookup never fails a download.
func (manager *Manager) fetchLyricsQuietly(ctx context.Context, videoID string) {
	if manager.lyrics == nil {
		return
	}
	downloads, err := manager.loadDownloads(ctx, `WHERE video_id = ?`, videoID)
	if err != nil || len(downloads) == 0 {
		return
	}
	item := downloads[0].item
	if item.Kind != music.ItemKindSong {
		return
	}
	ctx, cancel := context.WithTimeout(ctx, lyricsTimeout)
	defer cancel()
	_, _, err = manager.lyrics.Lyrics(ctx, item.Track, manager.lyricsOptions())
	if err != nil {
		manager.logger.Debug("download lyrics failed", "videoId", videoID, "error", err)
	}
}
