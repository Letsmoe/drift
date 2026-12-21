package innertube

import (
	"context"
	"errors"
	"fmt"
	"strconv"
	"strings"
	"time"
)

const (
	playabilityOK            = "OK"
	playabilityLoginRequired = "LOGIN_REQUIRED"
	// playabilityUnplayable is a video YouTube will not play here, e.g. "This
	// video is not available" for a region lock.
	playabilityUnplayable = "UNPLAYABLE"
	// playabilityVideoError is a removed or private video ("Video unavailable").
	playabilityVideoError = "ERROR"
)

// Format is one downloadable stream of a video. Formats whose URL is ciphered
// (signatureCipher) are left out, since this client does not solve ciphers.
type Format struct {
	Itag          int
	MimeType      string
	Bitrate       int
	ContentLength int64
	URL           string
}

// IsAudio reports whether the format carries audio only.
func (format Format) IsAudio() bool {
	return strings.HasPrefix(format.MimeType, "audio/")
}

// Loudness is how loud YouTube measured a track, in LUFS (more negative is quieter).
type Loudness struct {
	LUFS float64
	// Known is false when the response carried no measurement.
	Known bool
}

// Player is the playable part of a player response.
type Player struct {
	Formats   []Format
	ExpiresIn time.Duration
	Loudness  Loudness
}

// PlayabilityError is returned when YouTube refuses to play a video for a profile,
// e.g. "LOGIN_REQUIRED: Sign in to confirm you're not a bot".
type PlayabilityError struct {
	Profile string
	Status  string
	Reason  string
}

func (playabilityError *PlayabilityError) Error() string {
	return fmt.Sprintf("innertube player (%s): %s: %s", playabilityError.Profile, playabilityError.Status, playabilityError.Reason)
}

// ErrUnavailable matches, through errors.Is, a PlayabilityError whose refusal is
// permanent for this viewer: the video is region-locked, removed or not
// licensed for them. The bot check (LOGIN_REQUIRED) and age checks are not
// permanent and never match.
var ErrUnavailable = errors.New("video is not available")

// Is makes a permanent refusal match [ErrUnavailable]. The status decides, as
// the reason is localized.
func (playabilityError *PlayabilityError) Is(target error) bool {
	if target != ErrUnavailable {
		return false
	}
	return playabilityError.Status == playabilityUnplayable || playabilityError.Status == playabilityVideoError
}

type playerRequest struct {
	Context        requestContext `json:"context"`
	VideoID        string         `json:"videoId"`
	ContentCheckOK bool           `json:"contentCheckOk"`
	RacyCheckOK    bool           `json:"racyCheckOk"`
}

type playerResponse struct {
	PlayabilityStatus struct {
		Status string
		Reason string
	}
	StreamingData struct {
		ExpiresInSeconds string
		AdaptiveFormats  []adaptiveFormat
	}
	PlayerConfig struct {
		AudioConfig struct {
			// TrackAbsoluteLoudnessLkfs and PerceptualLoudnessDb carry the same
			// measurement in LUFS today; the older LoudnessDb is relative to
			// LoudnessTargetLkfs.
			TrackAbsoluteLoudnessLkfs *float64
			PerceptualLoudnessDb      *float64
			LoudnessDb                *float64
			LoudnessTargetLkfs        *float64
		}
	}
}

type adaptiveFormat struct {
	Itag          int
	MimeType      string
	Bitrate       int
	ContentLength string
	URL           string
}

// defaultPlayerRetryDelays are the pauses before each repeat of a player
// request that YouTube answered with LOGIN_REQUIRED. Anonymous VISIONOS
// requests get "Sign in to confirm you're not a bot" for about a third of all
// videos at random, and the same video usually plays on the next request, more
// often with a fresh visitor ID. Requests sent back to back all fall into the
// same short refusal window, so they are spaced out; a song start waits on
// this, so the total stays at about 3.5 s (at most 5.25 s with the jitter).
var defaultPlayerRetryDelays = []time.Duration{500 * time.Millisecond, time.Second, 2 * time.Second}

// Player requests the streams of videoID as profile. After a bot check it
// waits, then asks again with a fresh visitor ID, once per entry of the
// client's player retry delays.
func (client *Client) Player(ctx context.Context, profile Profile, videoID string) (Player, error) {
	call, err := client.visitorCall(ctx, profile, "player", func(context requestContext) any {
		return playerRequest{Context: context, VideoID: videoID, ContentCheckOK: true, RacyCheckOK: true}
	})
	if err != nil {
		return Player{}, err
	}

	player, err := client.playerOnce(ctx, profile, call)
	for _, delay := range client.playerRetryDelays {
		if !isLoginRequired(err) {
			break
		}
		waitErr := waitWithJitter(ctx, delay)
		if waitErr != nil {
			return Player{}, errors.Join(err, waitErr)
		}
		call = client.withFreshVisitorData(ctx, call)
		player, err = client.playerOnce(ctx, profile, call)
	}
	return player, err
}

func (client *Client) playerOnce(ctx context.Context, profile Profile, call apiCall) (Player, error) {
	var response playerResponse
	if err := client.post(ctx, call, &response); err != nil {
		return Player{}, err
	}
	return parsePlayer(profile, response)
}

// isLoginRequired matches the bot check by status only: its reason is
// localized. An age-restricted video answers the same and is asked again in
// vain, which costs a few requests.
func isLoginRequired(err error) bool {
	var playabilityError *PlayabilityError
	return errors.As(err, &playabilityError) && playabilityError.Status == playabilityLoginRequired
}

func parsePlayer(profile Profile, response playerResponse) (Player, error) {
	status := response.PlayabilityStatus
	if status.Status != playabilityOK {
		return Player{}, &PlayabilityError{Profile: profile.Name, Status: status.Status, Reason: status.Reason}
	}

	expiresInSeconds, _ := strconv.Atoi(response.StreamingData.ExpiresInSeconds)
	return Player{
		Formats:   parseFormats(response.StreamingData.AdaptiveFormats),
		ExpiresIn: time.Duration(expiresInSeconds) * time.Second,
		Loudness:  parseLoudness(response),
	}, nil
}

// defaultLoudnessTarget is YouTube's own reference when a response names none.
const defaultLoudnessTarget = -14.0

func parseLoudness(response playerResponse) Loudness {
	audio := response.PlayerConfig.AudioConfig
	if audio.TrackAbsoluteLoudnessLkfs != nil {
		return Loudness{LUFS: *audio.TrackAbsoluteLoudnessLkfs, Known: true}
	}
	if audio.PerceptualLoudnessDb != nil {
		return Loudness{LUFS: *audio.PerceptualLoudnessDb, Known: true}
	}
	if audio.LoudnessDb != nil {
		target := defaultLoudnessTarget
		if audio.LoudnessTargetLkfs != nil {
			target = *audio.LoudnessTargetLkfs
		}
		return Loudness{LUFS: target + *audio.LoudnessDb, Known: true}
	}
	return Loudness{}
}

func parseFormats(adaptiveFormats []adaptiveFormat) []Format {
	formats := []Format{}
	for _, adaptive := range adaptiveFormats {
		if adaptive.URL == "" {
			continue
		}
		contentLength, _ := strconv.ParseInt(adaptive.ContentLength, 10, 64)
		formats = append(formats, Format{
			Itag:          adaptive.Itag,
			MimeType:      adaptive.MimeType,
			Bitrate:       adaptive.Bitrate,
			ContentLength: contentLength,
			URL:           adaptive.URL,
		})
	}
	return formats
}
