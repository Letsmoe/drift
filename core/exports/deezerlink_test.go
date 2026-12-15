package exports

import (
	"context"
	"errors"
	"net/http"
	"net/http/httptest"
	"testing"
)

func TestParseDeezerLink(t *testing.T) {
	cases := map[string]DeezerReference{
		"https://www.deezer.com/en/playlist/908622995":                      {Kind: "playlist", ID: "908622995"},
		"https://www.deezer.com/playlist/1?utm_source=deezer":               {Kind: "playlist", ID: "1"},
		"https://deezer.com/fr/album/302127":                                {Kind: "album", ID: "302127"},
		"https://www.deezer.com/de/playlist/12345?utm_content=playlist-123": {Kind: "playlist", ID: "12345"},
	}
	for link, want := range cases {
		got, err := ParseDeezerLink(link)
		if err != nil || got != want {
			t.Errorf("ParseDeezerLink(%q) = %+v, %v; want %+v", link, got, err, want)
		}
	}
	for _, link := range []string{"https://www.deezer.com/en/track/3135556", "https://open.spotify.com/playlist/abc", "not a link", "https://example.com/deezer.com/playlist/1"} {
		_, err := ParseDeezerLink(link)
		if !errors.Is(err, ErrUnsupportedDeezerLink) {
			t.Errorf("ParseDeezerLink(%q) err = %v, want ErrUnsupportedDeezerLink", link, err)
		}
	}
}

const deezerPlaylistAnswer = `{"id":5,"title":"En mode 60","description":"Hits","nb_tracks":3,
"tracks":{"data":[{"title":"Hey Jude","duration":429,"artist":{"name":"The Beatles"},"album":{"title":"1"}}]}}`

const deezerTracksAnswer = `{"data":[
{"title":"Yesterday","duration":125,"artist":{"name":"The Beatles"},"album":{"title":"Help!"}},
{"title":"Help!","duration":139,"artist":{"name":"The Beatles"},"album":{"title":"Help!"}}]}`

func deezerTestServer(t *testing.T) *DeezerFetcher {
	t.Helper()
	mux := http.NewServeMux()
	mux.HandleFunc("/playlist/5", func(writer http.ResponseWriter, _ *http.Request) {
		_, _ = writer.Write([]byte(deezerPlaylistAnswer))
	})
	mux.HandleFunc("/playlist/5/tracks", func(writer http.ResponseWriter, request *http.Request) {
		if request.URL.Query().Get("index") != "1" {
			t.Errorf("index = %q, want the number of tracks already loaded", request.URL.Query().Get("index"))
		}
		_, _ = writer.Write([]byte(deezerTracksAnswer))
	})
	mux.HandleFunc("/album/302127", func(writer http.ResponseWriter, _ *http.Request) {
		_, _ = writer.Write([]byte(`{"title":"Discovery","artist":{"name":"Daft Punk"}}`))
	})
	mux.HandleFunc("/playlist/6", func(writer http.ResponseWriter, _ *http.Request) {
		_, _ = writer.Write([]byte(`{"error":{"type":"DataException","message":"no data","code":800}}`))
	})
	server := httptest.NewServer(mux)
	t.Cleanup(server.Close)
	return NewDeezerFetcherFor(server.Client(), server.URL)
}

func TestDeezerFetchPlaylistFollowsTrackPages(t *testing.T) {
	collection, err := deezerTestServer(t).Fetch(context.Background(), "https://www.deezer.com/en/playlist/5")
	if err != nil {
		t.Fatalf("fetch: %v", err)
	}
	playlists := collection.Library.Playlists
	if len(playlists) != 1 || playlists[0].Key != "deezer:playlist:5" || playlists[0].Name != "En mode 60" || len(playlists[0].Tracks) != 3 {
		t.Fatalf("playlists = %+v", playlists)
	}
	if playlists[0].Tracks[0].DurationMillis != 429000 || playlists[0].Tracks[2].Title != "Help!" {
		t.Errorf("tracks = %+v", playlists[0].Tracks)
	}
}

func TestDeezerFetchAlbumAndMissing(t *testing.T) {
	fetcher := deezerTestServer(t)
	collection, err := fetcher.Fetch(context.Background(), "https://www.deezer.com/en/album/302127")
	if err != nil || len(collection.Library.Albums) != 1 || collection.Library.Albums[0].Artist != "Daft Punk" {
		t.Errorf("album = %+v, %v", collection.Library.Albums, err)
	}
	_, err = fetcher.Fetch(context.Background(), "https://www.deezer.com/en/playlist/6")
	if !errors.Is(err, ErrDeezerNotFound) {
		t.Errorf("err = %v, want ErrDeezerNotFound", err)
	}
}
