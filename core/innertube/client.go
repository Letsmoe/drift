// Package innertube is a client for YouTube's internal InnerTube API.
package innertube

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"math/rand/v2"
	"net/http"
	"strconv"
	"strings"
	"sync"
	"time"
)

const defaultTimeout = 15 * time.Second

// defaultRetryDelays are the pauses before each retry of an anonymous request
// YouTube refused with a transient status. It intermittently answers 403 to
// requests that go through minutes later, so the pauses are long enough to
// matter; each is randomized between half and one and a half times its length.
var defaultRetryDelays = []time.Duration{time.Second, 3 * time.Second}

// maxErrorBodyBytes bounds how much of a refused response is kept for diagnosis.
const maxErrorBodyBytes = 256

// Client sends InnerTube requests. It is safe for concurrent use.
type Client struct {
	httpClient *http.Client
	// baseURL replaces every profile's host when set, e.g. with a test server.
	baseURL  string
	language string
	region   string
	// retryDelays are the pauses before each retry; one entry per retry.
	retryDelays []time.Duration
	// playerRetryDelays are the pauses before each repeat of a player request
	// answered with a bot check; one entry per repeat.
	playerRetryDelays []time.Duration

	visitorMutex sync.Mutex
	visitorData  string
}

// Option configures a Client.
type Option func(*Client)

// WithHTTPClient replaces the default HTTP client.
func WithHTTPClient(httpClient *http.Client) Option {
	return func(client *Client) {
		client.httpClient = httpClient
	}
}

// WithBaseURL sends all requests to baseURL instead of the profiles' hosts.
func WithBaseURL(baseURL string) Option {
	return func(client *Client) {
		client.baseURL = baseURL
	}
}

// WithLocale sets the language (hl) and region (gl) YouTube localizes results for.
func WithLocale(language, region string) Option {
	return func(client *Client) {
		client.language = language
		client.region = region
	}
}

// WithVisitorData reuses a visitor ID from an earlier session instead of requesting one.
func WithVisitorData(visitorData string) Option {
	return func(client *Client) {
		client.visitorData = visitorData
	}
}

// NewClient creates a client with English/US defaults.
func NewClient(options ...Option) *Client {
	client := &Client{
		httpClient:        &http.Client{Timeout: defaultTimeout},
		language:          "en",
		region:            "US",
		retryDelays:       defaultRetryDelays,
		playerRetryDelays: defaultPlayerRetryDelays,
	}
	for _, option := range options {
		option(client)
	}
	return client
}

// StatusError is returned when InnerTube answers with a non-200 status.
type StatusError struct {
	Endpoint   string
	StatusCode int
	// Body is the start of the response body, kept to tell refusals apart.
	Body string
}

func (statusError *StatusError) Error() string {
	message := fmt.Sprintf("innertube %s: unexpected status %d", statusError.Endpoint, statusError.StatusCode)
	if statusError.Body == "" {
		return message
	}
	return message + ": " + statusError.Body
}

// newStatusError reads the start of httpResponse's body into a StatusError.
func newStatusError(endpoint string, httpResponse *http.Response) *StatusError {
	body, _ := io.ReadAll(io.LimitReader(httpResponse.Body, maxErrorBodyBytes))
	return &StatusError{
		Endpoint:   endpoint,
		StatusCode: httpResponse.StatusCode,
		Body:       strings.Join(strings.Fields(string(body)), " "),
	}
}

func (client *Client) requestContext(profile Profile, visitorData string) requestContext {
	return requestContext{
		Client: clientInfo{
			ClientName:    profile.Name,
			ClientVersion: profile.Version,
			UserAgent:     profile.UserAgent,
			DeviceMake:    profile.DeviceMake,
			DeviceModel:   profile.DeviceModel,
			OSName:        profile.OSName,
			OSVersion:     profile.OSVersion,
			Language:      client.language,
			Region:        client.region,
			VisitorData:   visitorData,
		},
	}
}

type apiCall struct {
	profile     Profile
	endpoint    string
	visitorData string
	payload     any
	// buildPayload rebuilds payload for a new visitor ID; nil when the call has no visitor ID.
	buildPayload func(requestContext) any
	// session is set for requests that act as the signed-in user; nil means anonymous.
	session *Session
}

// post sends call, retrying an anonymous call YouTube refused with a
// transient status. A 403 may mean the visitor ID got flagged, so the retry
// uses a fresh one. A signed-in call is never retried: there a 403 means the
// session expired. Stream URL failures are not seen here; the stream package
// re-resolves those itself.
func (client *Client) post(ctx context.Context, call apiCall, response any) error {
	err := client.postOnce(ctx, call, response)
	for _, delay := range client.retryDelays {
		if call.session != nil || !isTransient(err) {
			return err
		}
		waitErr := waitWithJitter(ctx, delay)
		if waitErr != nil {
			return errors.Join(err, waitErr)
		}
		if isForbidden(err) {
			call = client.withFreshVisitorData(ctx, call)
		}
		err = client.postOnce(ctx, call, response)
	}
	return err
}

// waitWithJitter sleeps between half and one and a half times delay, or until ctx ends.
func waitWithJitter(ctx context.Context, delay time.Duration) error {
	jittered := delay
	if delay > 0 {
		jittered = delay/2 + rand.N(delay)
	}
	timer := time.NewTimer(jittered)
	defer timer.Stop()
	select {
	case <-ctx.Done():
		return fmt.Errorf("innertube retry wait: %w", ctx.Err())
	case <-timer.C:
		return nil
	}
}

func isForbidden(err error) bool {
	var statusError *StatusError
	return errors.As(err, &statusError) && statusError.StatusCode == http.StatusForbidden
}

// withFreshVisitorData returns call with a newly requested visitor ID. When
// none can be fetched the call is returned unchanged and the retry goes on
// with the old one.
func (client *Client) withFreshVisitorData(ctx context.Context, call apiCall) apiCall {
	if call.visitorData == "" || call.buildPayload == nil {
		return call
	}
	visitorData, err := client.refreshVisitorData(ctx, call.visitorData)
	if err != nil {
		return call
	}
	call.visitorData = visitorData
	call.payload = call.buildPayload(client.requestContext(call.profile, visitorData))
	return call
}

// isTransient reports whether err is a status YouTube often answers once and
// not on the next attempt: 403, 429 and server errors.
func isTransient(err error) bool {
	var statusError *StatusError
	if !errors.As(err, &statusError) {
		return false
	}
	code := statusError.StatusCode
	return code == http.StatusForbidden || code == http.StatusTooManyRequests || code >= http.StatusInternalServerError
}

func (client *Client) postOnce(ctx context.Context, call apiCall, response any) error {
	request, err := client.newRequest(ctx, call)
	if err != nil {
		return err
	}

	httpResponse, err := client.httpClient.Do(request)
	if err != nil {
		return fmt.Errorf("innertube %s: %w", call.endpoint, err)
	}
	// The body is fully read or abandoned on error; a failed close changes nothing.
	defer func() { _ = httpResponse.Body.Close() }()

	if call.session != nil {
		return decodeSessionResponse(call, httpResponse, response)
	}
	if httpResponse.StatusCode != http.StatusOK {
		return newStatusError(call.endpoint, httpResponse)
	}
	if err := json.NewDecoder(httpResponse.Body).Decode(response); err != nil {
		return fmt.Errorf("innertube %s: decode response: %w", call.endpoint, err)
	}
	return nil
}

func (client *Client) newRequest(ctx context.Context, call apiCall) (*http.Request, error) {
	body, err := json.Marshal(call.payload)
	if err != nil {
		return nil, fmt.Errorf("innertube %s: encode request: %w", call.endpoint, err)
	}

	url := client.endpointURL(call.profile, call.endpoint)
	request, err := http.NewRequestWithContext(ctx, http.MethodPost, url, bytes.NewReader(body))
	if err != nil {
		return nil, fmt.Errorf("innertube %s: build request: %w", call.endpoint, err)
	}

	request.Header.Set("Content-Type", "application/json")
	request.Header.Set("Origin", call.profile.origin())
	request.Header.Set("User-Agent", call.profile.UserAgent)
	request.Header.Set("X-YouTube-Client-Name", strconv.Itoa(call.profile.ID))
	request.Header.Set("X-YouTube-Client-Version", call.profile.Version)
	if call.visitorData != "" {
		request.Header.Set("X-Goog-Visitor-Id", call.visitorData)
	}
	if call.session != nil {
		setSessionHeaders(request, *call.session)
	}
	return request, nil
}

func (client *Client) endpointURL(profile Profile, endpoint string) string {
	baseURL := profile.origin()
	if client.baseURL != "" {
		baseURL = client.baseURL
	}
	return baseURL + "/youtubei/v1/" + endpoint + "?prettyPrint=false"
}
