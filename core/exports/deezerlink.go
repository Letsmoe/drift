package exports

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"strings"
	"time"

	"github.com/letsmoe/drift/core/spotify"
)

const (
	deezerAPIURL       = "https://api.deezer.com"
	deezerFetchTimeout = 20 * time.Second
	deezerPageSize     = 100
	deezerMaxPages     = 50
	maxAPIResponse     = 8 << 20
)

// ErrUnsupportedDeezerLink means a link is not a Deezer playlist or album.
var ErrUnsupportedDeezerLink = errors.New("exports: not a Deezer playlist or album link")

// ErrDeezerNotFound means Deezer has no public playlist or album behind a link.
var ErrDeezerNotFound = errors.New("exports: Deezer has no public playlist or album there")

// DeezerFetcher reads public playlists and albums from Deezer's open API, which
// needs no key for public content.
type DeezerFetcher struct {
	client  *http.Client
	baseURL string
}

// NewDeezerFetcher returns a fetcher for api.deezer.com.
func NewDeezerFetcher() *DeezerFetcher {
	return &DeezerFetcher{client: &http.Client{Timeout: deezerFetchTimeout}, baseURL: deezerAPIURL}
}

// NewDeezerFetcherFor reads from baseURL with client, for tests.
func NewDeezerFetcherFor(client *http.Client, baseURL string) *DeezerFetcher {
	return &DeezerFetcher{client: client, baseURL: strings.TrimRight(baseURL, "/")}
}

// DeezerReference points at one public playlist or album.
type DeezerReference struct {
	Kind string
	ID   string
}

// ParseDeezerLink understands deezer.com links of playlists and albums, with
// or without a language segment.
func ParseDeezerLink(text string) (DeezerReference, error) {
	text = strings.TrimSpace(text)
	parsed, err := url.Parse(text)
	if err != nil || !isDeezerHost(parsed.Hostname()) {
		return DeezerReference{}, fmt.Errorf("%w: %q", ErrUnsupportedDeezerLink, text)
	}
	match := deezerLinkPattern.FindStringSubmatch(parsed.Hostname() + parsed.Path)
	if match == nil || (match[1] != "playlist" && match[1] != "album") {
		return DeezerReference{}, fmt.Errorf("%w: %q", ErrUnsupportedDeezerLink, text)
	}
	return DeezerReference{Kind: match[1], ID: match[2]}, nil
}

func isDeezerHost(host string) bool {
	return host == "deezer.com" || strings.HasSuffix(host, ".deezer.com")
}

type deezerTrackJSON struct {
	Title    string `json:"title"`
	Duration int    `json:"duration"`
	Artist   struct {
		Name string `json:"name"`
	} `json:"artist"`
	Album struct {
		Title string `json:"title"`
	} `json:"album"`
}

type deezerPlaylistJSON struct {
	Title       string `json:"title"`
	Description string `json:"description"`
	TrackCount  int    `json:"nb_tracks"`
	Tracks      struct {
		Data []deezerTrackJSON `json:"data"`
	} `json:"tracks"`
}

type deezerAlbumJSON struct {
	Title  string `json:"title"`
	Artist struct {
		Name string `json:"name"`
	} `json:"artist"`
}

type deezerErrorJSON struct {
	Error *struct {
		Message string `json:"message"`
	} `json:"error"`
}

// Fetch loads the public playlist or album behind link. A playlist comes back
// as one playlist with all its tracks, an album as one saved album.
func (fetcher *DeezerFetcher) Fetch(ctx context.Context, link string) (Collection, error) {
	reference, err := ParseDeezerLink(link)
	if err != nil {
		return Collection{}, err
	}
	collection := Collection{Library: newLibrary(), Plays: []Play{}}
	if reference.Kind == "album" {
		return collection, fetcher.addAlbum(ctx, &collection, reference.ID)
	}
	return collection, fetcher.addPlaylist(ctx, &collection, reference.ID)
}

func (fetcher *DeezerFetcher) addAlbum(ctx context.Context, collection *Collection, id string) error {
	var album deezerAlbumJSON
	err := fetcher.get(ctx, "/album/"+id, &album)
	if err != nil {
		return err
	}
	collection.Library.Albums = append(collection.Library.Albums, spotify.Album{Title: album.Title, Artist: album.Artist.Name})
	return nil
}

func (fetcher *DeezerFetcher) addPlaylist(ctx context.Context, collection *Collection, id string) error {
	var playlist deezerPlaylistJSON
	err := fetcher.get(ctx, "/playlist/"+id, &playlist)
	if err != nil {
		return err
	}
	tracks, err := fetcher.allTracks(ctx, id, playlist)
	if err != nil {
		return err
	}
	collection.Library.Playlists = append(collection.Library.Playlists, spotify.Playlist{
		Key: deezerPlaylistKeyPrefix + id, Name: playlist.Title, Description: playlist.Description, Tracks: tracks,
	})
	return nil
}

// allTracks continues with the track pages when the playlist answer held only
// the first ones.
func (fetcher *DeezerFetcher) allTracks(ctx context.Context, id string, playlist deezerPlaylistJSON) ([]spotify.Track, error) {
	loaded := playlist.Tracks.Data
	for page := 0; page < deezerMaxPages && len(loaded) < playlist.TrackCount; page++ {
		var next struct {
			Data []deezerTrackJSON `json:"data"`
		}
		path := fmt.Sprintf("/playlist/%s/tracks?index=%d&limit=%d", id, len(loaded), deezerPageSize)
		err := fetcher.get(ctx, path, &next)
		if err != nil {
			return nil, err
		}
		if len(next.Data) == 0 {
			break
		}
		loaded = append(loaded, next.Data...)
	}
	tracks := make([]spotify.Track, 0, len(loaded))
	for _, entry := range loaded {
		tracks = append(tracks, deezerAPITrack(entry))
	}
	return tracks, nil
}

func deezerAPITrack(entry deezerTrackJSON) spotify.Track {
	return spotify.Track{
		Title:          entry.Title,
		Artists:        splitSingleArtist(entry.Artist.Name),
		Album:          entry.Album.Title,
		DurationMillis: entry.Duration * 1000,
	}
}

func (fetcher *DeezerFetcher) get(ctx context.Context, path string, into any) error {
	request, err := http.NewRequestWithContext(ctx, http.MethodGet, fetcher.baseURL+path, http.NoBody)
	if err != nil {
		return fmt.Errorf("exports: build Deezer request: %w", err)
	}
	response, err := fetcher.client.Do(request)
	if err != nil {
		return fmt.Errorf("exports: reach Deezer: %w", err)
	}
	defer func() { _ = response.Body.Close() }()
	body, err := io.ReadAll(io.LimitReader(response.Body, maxAPIResponse))
	if err != nil {
		return fmt.Errorf("exports: read Deezer answer: %w", err)
	}
	return decodeDeezerBody(body, into)
}

// decodeDeezerBody reads an answer; Deezer reports errors as a 200 with an
// "error" object.
func decodeDeezerBody(body []byte, into any) error {
	var failure deezerErrorJSON
	err := json.Unmarshal(body, &failure)
	if err == nil && failure.Error != nil {
		return fmt.Errorf("%w (%s)", ErrDeezerNotFound, failure.Error.Message)
	}
	err = json.Unmarshal(body, into)
	if err != nil {
		return fmt.Errorf("exports: read Deezer answer: %w", err)
	}
	return nil
}
