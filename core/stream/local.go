package stream

import (
	"fmt"
	"io"
	"net/http"
	"net/url"
	"os"
	"time"
)

// LocalFile is stored media that stands in for a remote stream or cover. It is
// reached through Open and not a path, because a download may live where the
// platform, not the file system, decides (Android's shared Music folder).
type LocalFile struct {
	MimeType string
	// Size is the length in bytes.
	Size int64
	// Open starts a read of the content from the beginning; the caller closes it.
	Open func() (io.ReadSeekCloser, error)
}

// LocalPath is a LocalFile that reads the file at path.
func LocalPath(path, mimeType string) (LocalFile, error) {
	info, err := os.Stat(path)
	if err != nil {
		return LocalFile{}, fmt.Errorf("stream: local file: %w", err)
	}
	open := func() (io.ReadSeekCloser, error) {
		return os.Open(path)
	}
	return LocalFile{MimeType: mimeType, Size: info.Size(), Open: open}, nil
}

// LocalFiles finds downloaded media. The proxy asks it before going to the CDN.
type LocalFiles interface {
	AudioFile(videoID string) (LocalFile, bool)
	CoverFile(videoID string) (LocalFile, bool)
}

// SetLocalFiles makes the proxy serve downloaded audio from local and expose
// covers at CoverPath. It is safe to call while the proxy is serving.
func (proxy *Proxy) SetLocalFiles(local LocalFiles) {
	proxy.local.Store(&local)
}

// CoverPath returns the proxy path of videoID's downloaded cover image.
func CoverPath(videoID string) string {
	return "/cover/" + url.PathEscape(videoID)
}

func (proxy *Proxy) localFiles() LocalFiles {
	local := proxy.local.Load()
	if local == nil {
		return nil
	}
	return *local
}

// serveLocalAudio answers from the downloaded file and reports whether it did.
// http.ServeContent handles Range, so seeking works offline too.
func (proxy *Proxy) serveLocalAudio(writer http.ResponseWriter, request *http.Request, videoID string) bool {
	local := proxy.localFiles()
	if local == nil {
		return false
	}
	file, found := local.AudioFile(videoID)
	if !found {
		return false
	}
	served := proxy.serveFile(writer, request, file)
	if served {
		proxy.logger.Debug("stream local", "videoId", videoID, "range", request.Header.Get("Range"))
	}
	return served
}

func (proxy *Proxy) serveCover(writer http.ResponseWriter, request *http.Request) {
	local := proxy.localFiles()
	if local == nil {
		http.NotFound(writer, request)
		return
	}
	file, found := local.CoverFile(request.PathValue("videoId"))
	if !found || !proxy.serveFile(writer, request, file) {
		http.NotFound(writer, request)
	}
}

// serveFile reports false when the file cannot be opened, so callers can fall back.
func (proxy *Proxy) serveFile(writer http.ResponseWriter, request *http.Request, file LocalFile) bool {
	if file.Open == nil {
		return false
	}
	opened, err := file.Open()
	if err != nil {
		proxy.logger.Warn("open local file", "error", err)
		return false
	}
	defer func() { _ = opened.Close() }()
	writer.Header().Set("Content-Type", file.MimeType)
	writer.Header().Set("Cache-Control", "no-store")
	http.ServeContent(writer, request, "", time.Time{}, opened)
	return true
}
