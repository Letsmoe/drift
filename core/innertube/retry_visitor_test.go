package innertube

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"net/http"
	"net/http/httptest"
	"os"
	"strings"
	"sync"
	"testing"
	"time"
)

const refusalBody = `{"error":{"code":403,"message":"Forbidden","status":"PERMISSION_DENIED"}}`

// refusalServer answers the first refusals requests to next with 403, then the
// radio fixture, and hands out a new visitor ID on every visitor_id request.
type refusalServer struct {
	*httptest.Server

	mutex            sync.Mutex
	visitorRequests  int
	nextVisitorIDs   []string
	nextBodyVisitors []string
	refusals         int
}

func newRefusalServer(t *testing.T, refusals int) *refusalServer {
	t.Helper()
	fixture, err := os.ReadFile("testdata/radio.json")
	if err != nil {
		t.Fatal(err)
	}
	server := &refusalServer{refusals: refusals}
	server.Server = httptest.NewServer(http.HandlerFunc(func(writer http.ResponseWriter, request *http.Request) {
		server.mutex.Lock()
		defer server.mutex.Unlock()
		if strings.HasSuffix(request.URL.Path, "visitor_id") {
			server.visitorRequests++
			_, _ = fmt.Fprintf(writer, `{"responseContext":{"visitorData":"visitor-%d"}}`, server.visitorRequests)
			return
		}
		server.recordNextRequest(request)
		if len(server.nextVisitorIDs) <= server.refusals {
			writer.WriteHeader(http.StatusForbidden)
			_, _ = writer.Write([]byte(refusalBody))
			return
		}
		_, _ = writer.Write(fixture)
	}))
	t.Cleanup(server.Close)
	return server
}

func (server *refusalServer) recordNextRequest(request *http.Request) {
	var body struct {
		Context struct {
			Client struct {
				VisitorData string
			}
		}
	}
	_ = json.NewDecoder(request.Body).Decode(&body)
	server.nextVisitorIDs = append(server.nextVisitorIDs, request.Header.Get("X-Goog-Visitor-Id"))
	server.nextBodyVisitors = append(server.nextBodyVisitors, body.Context.Client.VisitorData)
}

func TestNextRetriesWithAFreshVisitorID(t *testing.T) {
	server := newRefusalServer(t, 1)
	tracks, err := clientWithoutRetryPause(server.URL).Radio(t.Context(), "UM6Cts99XdA")
	if err != nil {
		t.Fatalf("radio after one 403: %v", err)
	}
	if len(tracks) == 0 {
		t.Error("radio answered no tracks")
	}

	want := []string{"visitor-1", "visitor-2"}
	if fmt.Sprint(server.nextVisitorIDs) != fmt.Sprint(want) {
		t.Errorf("visitor ID headers = %v, want %v", server.nextVisitorIDs, want)
	}
	if fmt.Sprint(server.nextBodyVisitors) != fmt.Sprint(want) {
		t.Errorf("visitor IDs in the request bodies = %v, want %v", server.nextBodyVisitors, want)
	}
}

func TestNextKeepsTheFreshVisitorIDForLaterRequests(t *testing.T) {
	server := newRefusalServer(t, 1)
	client := clientWithoutRetryPause(server.URL)
	if _, err := client.Radio(t.Context(), "UM6Cts99XdA"); err != nil {
		t.Fatal(err)
	}
	visitorData, err := client.VisitorData(t.Context())
	if err != nil {
		t.Fatal(err)
	}
	if visitorData != "visitor-2" || server.visitorRequests != 2 {
		t.Errorf("visitor ID %q after %d requests, want visitor-2 after 2", visitorData, server.visitorRequests)
	}
}

func TestNextGivesUpAfterTheAttemptLimit(t *testing.T) {
	server := newRefusalServer(t, 100)
	_, err := clientWithoutRetryPause(server.URL).Radio(t.Context(), "UM6Cts99XdA")

	var statusError *StatusError
	if !errors.As(err, &statusError) || statusError.StatusCode != http.StatusForbidden {
		t.Fatalf("err = %v, want a typed 403", err)
	}
	if !strings.Contains(statusError.Body, "PERMISSION_DENIED") {
		t.Errorf("status error body = %q, want the refusal's text", statusError.Body)
	}
	if len(server.nextVisitorIDs) != 3 {
		t.Errorf("next requests = %d, want 3 (one try, two retries)", len(server.nextVisitorIDs))
	}
}

func TestNextStopsRetryingWhenTheContextEnds(t *testing.T) {
	server := newRefusalServer(t, 100)
	client := NewClient(WithBaseURL(server.URL))
	client.retryDelays = []time.Duration{time.Hour, time.Hour}

	ctx, cancel := context.WithTimeout(t.Context(), 50*time.Millisecond)
	defer cancel()
	started := time.Now()
	_, err := client.Radio(ctx, "UM6Cts99XdA")

	if time.Since(started) > 5*time.Second {
		t.Fatal("the retry did not stop at the context deadline")
	}
	var statusError *StatusError
	if !errors.As(err, &statusError) || !errors.Is(err, context.DeadlineExceeded) {
		t.Errorf("err = %v, want the 403 and the deadline", err)
	}
	if len(server.nextVisitorIDs) != 1 {
		t.Errorf("next requests = %d, want 1", len(server.nextVisitorIDs))
	}
}

func TestSignedInRefusalIsNotRetried(t *testing.T) {
	server := newRefusalServer(t, 100)
	client := NewAccountClient(Session{CookieHeader: testCookieHeader}, WithBaseURL(server.URL))
	client.client.retryDelays = []time.Duration{0, 0}

	_, err := client.LikedSongs(t.Context())
	if !errors.Is(err, ErrSessionExpired) {
		t.Errorf("err = %v, want ErrSessionExpired", err)
	}
	if server.visitorRequests != 1 {
		t.Errorf("visitor requests = %d, want 1 (no refresh for a signed-in call)", server.visitorRequests)
	}
}
