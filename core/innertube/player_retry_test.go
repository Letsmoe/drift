package innertube

import (
	"errors"
	"fmt"
	"net/http"
	"net/http/httptest"
	"os"
	"strings"
	"sync"
	"testing"
)

// botCheckServer answers the first refusals player requests with refusalStatus,
// then the VISIONOS player fixture, and hands out a new visitor ID on every
// visitor_id request.
type botCheckServer struct {
	*httptest.Server

	mutex             sync.Mutex
	visitorRequests   int
	playerVisitorIDs  []string
	refusals          int
	refusalStatusText string
}

func newBotCheckServer(t *testing.T, refusals int, refusalStatus string) *botCheckServer {
	t.Helper()
	fixture, err := os.ReadFile("testdata/player_visionos.json")
	if err != nil {
		t.Fatal(err)
	}
	server := &botCheckServer{refusals: refusals, refusalStatusText: refusalStatus}
	server.Server = httptest.NewServer(http.HandlerFunc(func(writer http.ResponseWriter, request *http.Request) {
		server.mutex.Lock()
		defer server.mutex.Unlock()
		if strings.HasSuffix(request.URL.Path, "visitor_id") {
			server.visitorRequests++
			_, _ = fmt.Fprintf(writer, `{"responseContext":{"visitorData":"visitor-%d"}}`, server.visitorRequests)
			return
		}
		server.playerVisitorIDs = append(server.playerVisitorIDs, request.Header.Get("X-Goog-Visitor-Id"))
		if len(server.playerVisitorIDs) <= server.refusals {
			_, _ = fmt.Fprintf(writer, `{"playabilityStatus":{"status":%q,"reason":"Sign in to confirm you’re not a bot"}}`, server.refusalStatusText)
			return
		}
		_, _ = writer.Write(fixture)
	}))
	t.Cleanup(server.Close)
	return server
}

func TestPlayerAsksAgainWithAFreshVisitorIDAfterABotCheck(t *testing.T) {
	server := newBotCheckServer(t, 2, "LOGIN_REQUIRED")
	player, err := clientWithoutRetryPause(server.URL).Player(t.Context(), VisionOS, "dQw4w9WgXcQ")
	if err != nil {
		t.Fatalf("player after two bot checks: %v", err)
	}
	if len(player.Formats) == 0 {
		t.Error("player answered no formats")
	}
	want := []string{"visitor-1", "visitor-2", "visitor-3"}
	if fmt.Sprint(server.playerVisitorIDs) != fmt.Sprint(want) {
		t.Errorf("visitor IDs of the player requests = %v, want %v", server.playerVisitorIDs, want)
	}
}

func TestPlayerGivesUpAfterTheAttemptLimit(t *testing.T) {
	server := newBotCheckServer(t, 100, "LOGIN_REQUIRED")
	_, err := clientWithoutRetryPause(server.URL).Player(t.Context(), VisionOS, "dQw4w9WgXcQ")

	var playabilityError *PlayabilityError
	if !errors.As(err, &playabilityError) || playabilityError.Status != "LOGIN_REQUIRED" {
		t.Fatalf("err = %v, want the bot check", err)
	}
	if len(server.playerVisitorIDs) != playerAttempts {
		t.Errorf("player requests = %d, want %d", len(server.playerVisitorIDs), playerAttempts)
	}
}

func TestPlayerDoesNotAskAgainForAnUnplayableVideo(t *testing.T) {
	server := newBotCheckServer(t, 100, "UNPLAYABLE")
	_, err := clientWithoutRetryPause(server.URL).Player(t.Context(), VisionOS, "dQw4w9WgXcQ")

	var playabilityError *PlayabilityError
	if !errors.As(err, &playabilityError) || playabilityError.Status != "UNPLAYABLE" {
		t.Fatalf("err = %v, want UNPLAYABLE", err)
	}
	if len(server.playerVisitorIDs) != 1 {
		t.Errorf("player requests = %d, want 1", len(server.playerVisitorIDs))
	}
}
