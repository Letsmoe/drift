package stream

import (
	"io"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"

	"github.com/letsmoe/drift/core/innertube"
)

// qualityProxy is a proxy over a CDN that answers with its own request path,
// so a test sees which format the proxy fetched.
func qualityProxy(t *testing.T) *Proxy {
	t.Helper()
	cdn := httptest.NewServer(http.HandlerFunc(func(writer http.ResponseWriter, request *http.Request) {
		_, _ = io.WriteString(writer, request.URL.Path)
	}))
	t.Cleanup(cdn.Close)
	players := &fakePlayers{players: map[string]innertube.Player{
		"PRIMARY": {
			ExpiresIn: time.Hour,
			Formats: []innertube.Format{
				{Itag: 249, MimeType: opus.MimeType, Bitrate: 56000, URL: cdn.URL + "/low"},
				{Itag: 251, MimeType: opus.MimeType, Bitrate: 141000, URL: cdn.URL + "/high"},
			},
		},
	}}
	resolver := NewResolver(players, WithProfiles(primaryProfile))
	resolver.SetDataSaver(true)
	return NewProxy(resolver, slog.New(slog.DiscardHandler))
}

func TestProxyStreamsTheLowFormatWhileDataSaverIsOn(t *testing.T) {
	proxy := qualityProxy(t)

	response := requestPath(t, proxy, Path("video"))

	if response.body != "/low" {
		t.Errorf("proxy fetched %q, want /low", response.body)
	}
}

func TestProxyStreamsTheBestFormatForTheBestPath(t *testing.T) {
	proxy := qualityProxy(t)

	response := requestPath(t, proxy, BestPath("video"))

	if response.body != "/high" {
		t.Errorf("proxy fetched %q, want /high", response.body)
	}
}

func TestBestHandlerAlwaysStreamsTheBestFormat(t *testing.T) {
	proxy := qualityProxy(t)
	server := httptest.NewServer(proxy.BestHandler())
	t.Cleanup(server.Close)

	request, err := http.NewRequestWithContext(t.Context(), http.MethodGet, server.URL+Path("video"), nil)
	if err != nil {
		t.Fatal(err)
	}
	response, err := http.DefaultClient.Do(request)
	if err != nil {
		t.Fatal(err)
	}
	defer func() { _ = response.Body.Close() }()
	body, err := io.ReadAll(response.Body)
	if err != nil {
		t.Fatal(err)
	}

	if string(body) != "/high" {
		t.Errorf("best handler fetched %q, want /high", body)
	}
}
