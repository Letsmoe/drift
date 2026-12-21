package innertube

import (
	"errors"
	"testing"
	"time"
)

func TestPlayer(t *testing.T) {
	server := newFakeServer(t)
	server.respondWithFixture(t, "player", "testdata/player_visionos.json")

	player, err := server.client().Player(t.Context(), VisionOS, "UM6Cts99XdA")
	if err != nil {
		t.Fatal(err)
	}

	request := server.lastRequest(t, "player")
	if request.body["videoId"] != "UM6Cts99XdA" {
		t.Errorf("videoId = %v", request.body["videoId"])
	}
	if request.contextClient()["clientName"] != VisionOS.Name {
		t.Errorf("clientName = %v", request.contextClient()["clientName"])
	}
	if request.headers.Get("X-YouTube-Client-Name") != "101" {
		t.Errorf("X-YouTube-Client-Name = %q", request.headers.Get("X-YouTube-Client-Name"))
	}

	if player.ExpiresIn != 21540*time.Second {
		t.Errorf("ExpiresIn = %v", player.ExpiresIn)
	}
	// The ciphered itag 250 is dropped; video itag 137 stays (callers filter by IsAudio).
	itags := []int{}
	for _, format := range player.Formats {
		itags = append(itags, format.Itag)
	}
	if len(itags) != 3 || itags[0] != 137 || itags[1] != 140 || itags[2] != 251 {
		t.Errorf("itags = %v, want [137 140 251]", itags)
	}
	if !player.Formats[2].IsAudio() || player.Formats[2].ContentLength != 2558160 {
		t.Errorf("format 251 = %+v", player.Formats[2])
	}
}

func TestPlayerLoudness(t *testing.T) {
	server := newFakeServer(t)
	server.respondWithFixture(t, "player", "testdata/player_visionos.json")

	player, err := server.client().Player(t.Context(), VisionOS, "UM6Cts99XdA")
	if err != nil {
		t.Fatal(err)
	}

	if !player.Loudness.Known || player.Loudness.LUFS != -15.16 {
		t.Errorf("Loudness = %+v, want -15.16 LUFS", player.Loudness)
	}
}

func TestParseLoudnessFallbacks(t *testing.T) {
	relative := -2.0
	target := -14.0
	perceptual := -9.5

	var onlyRelative playerResponse
	onlyRelative.PlayerConfig.AudioConfig.LoudnessDb = &relative
	onlyRelative.PlayerConfig.AudioConfig.LoudnessTargetLkfs = &target
	if got := parseLoudness(onlyRelative); !got.Known || got.LUFS != -16 {
		t.Errorf("relative loudness = %+v, want -16 LUFS", got)
	}

	var onlyPerceptual playerResponse
	onlyPerceptual.PlayerConfig.AudioConfig.PerceptualLoudnessDb = &perceptual
	if got := parseLoudness(onlyPerceptual); !got.Known || got.LUFS != -9.5 {
		t.Errorf("perceptual loudness = %+v, want -9.5 LUFS", got)
	}

	if got := parseLoudness(playerResponse{}); got.Known {
		t.Errorf("empty response loudness = %+v, want unknown", got)
	}
}

func TestPermanentRefusalsAreUnavailable(t *testing.T) {
	cases := []struct {
		status      string
		unavailable bool
	}{
		{"UNPLAYABLE", true},
		{"ERROR", true},
		{"LOGIN_REQUIRED", false},
		{"AGE_CHECK_REQUIRED", false},
		{"CONTENT_CHECK_REQUIRED", false},
		{"LIVE_STREAM_OFFLINE", false},
	}
	for _, testCase := range cases {
		server := newFakeServer(t)
		server.responses["player"] = []byte(`{"playabilityStatus":{"status":"` + testCase.status + `","reason":"This video is not available"}}`)

		_, err := clientWithoutRetryPause(server.URL).Player(t.Context(), VisionOS, "pScduAnSxEQ")

		if errors.Is(err, ErrUnavailable) != testCase.unavailable {
			t.Errorf("%s: errors.Is(err, ErrUnavailable) = %v, want %v (err %v)", testCase.status, !testCase.unavailable, testCase.unavailable, err)
		}
	}
}

func TestPlayerPlayabilityError(t *testing.T) {
	server := newFakeServer(t)
	server.responses["player"] = []byte(`{"playabilityStatus":{"status":"LOGIN_REQUIRED","reason":"Sign in to confirm you're not a bot"}}`)

	client := server.client()
	client.playerRetryDelays = []time.Duration{0, 0, 0}
	_, err := client.Player(t.Context(), VisionOS, "UM6Cts99XdA")

	var playabilityError *PlayabilityError
	if !errors.As(err, &playabilityError) || playabilityError.Status != "LOGIN_REQUIRED" {
		t.Errorf("err = %v, want PlayabilityError LOGIN_REQUIRED", err)
	}
}
