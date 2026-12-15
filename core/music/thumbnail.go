package music

import (
	"net"
	"net/url"
	"strings"
)

const localCoverPathPrefix = "/cover/"

// IsLocalCover reports whether rawURL is a downloaded cover served by this
// process's loopback stream proxy (http://127.0.0.1:<port>/cover/<videoId>).
// The port is picked again on every start, so such a URL is only good for the
// run that made it and must never be stored.
func IsLocalCover(rawURL string) bool {
	parsed, err := url.Parse(rawURL)
	if err != nil {
		return false
	}
	if !strings.HasPrefix(parsed.Path, localCoverPathPrefix) {
		return false
	}
	address := net.ParseIP(parsed.Hostname())
	if address == nil {
		return parsed.Hostname() == "localhost"
	}
	return address.IsLoopback()
}

// FallbackThumbnails is YouTube's own still for videoID, for tracks that have
// no cover of their own. Square art uploads are centered in it.
func FallbackThumbnails(videoID string) []Thumbnail {
	if videoID == "" {
		return []Thumbnail{}
	}
	return []Thumbnail{{
		URL:    "https://i.ytimg.com/vi/" + url.PathEscape(videoID) + "/hqdefault.jpg",
		Width:  480,
		Height: 360,
	}}
}

// WithoutLocalCovers returns the thumbnails that do not point at the local stream proxy.
func WithoutLocalCovers(thumbnails []Thumbnail) []Thumbnail {
	remote := make([]Thumbnail, 0, len(thumbnails))
	for _, thumbnail := range thumbnails {
		if !IsLocalCover(thumbnail.URL) {
			remote = append(remote, thumbnail)
		}
	}
	return remote
}

// WithoutLocalCover drops thumbnails that point at the local stream proxy and
// uses FallbackThumbnails when nothing else is left.
func (track Track) WithoutLocalCover() Track {
	remote := WithoutLocalCovers(track.Thumbnails)
	if len(remote) == len(track.Thumbnails) {
		return track
	}
	if len(remote) == 0 {
		remote = FallbackThumbnails(track.VideoID)
	}
	track.Thumbnails = remote
	return track
}
