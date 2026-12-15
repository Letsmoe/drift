package stream

import (
	"context"
	"errors"
	"testing"
	"time"

	"github.com/letsmoe/drift/core/innertube"
)

// fakePlayers answers Player calls per profile name and counts them.
type fakePlayers struct {
	players map[string]innertube.Player
	errors  map[string]error
	calls   []string
}

func (players *fakePlayers) Player(_ context.Context, profile innertube.Profile, _ string) (innertube.Player, error) {
	players.calls = append(players.calls, profile.Name)
	if err, failed := players.errors[profile.Name]; failed {
		return innertube.Player{}, err
	}
	return players.players[profile.Name], nil
}

var (
	opus    = innertube.Format{Itag: 251, MimeType: `audio/webm; codecs="opus"`, Bitrate: 141465, URL: "https://cdn/251"}
	opusLow = innertube.Format{Itag: 250, MimeType: `audio/webm; codecs="opus"`, Bitrate: 71940, URL: "https://cdn/250"}
	aac     = innertube.Format{Itag: 140, MimeType: `audio/mp4; codecs="mp4a.40.2"`, Bitrate: 130993, URL: "https://cdn/140"}
	video   = innertube.Format{Itag: 137, MimeType: `video/mp4; codecs="avc1"`, Bitrate: 999999, URL: "https://cdn/137"}
)

var (
	primaryProfile  = innertube.Profile{Name: "PRIMARY"}
	fallbackProfile = innertube.Profile{Name: "FALLBACK"}
)

func TestResolvePrefersOpusWithHighestBitrate(t *testing.T) {
	players := &fakePlayers{players: map[string]innertube.Player{
		"PRIMARY": {Formats: []innertube.Format{video, aac, opusLow, opus}, ExpiresIn: time.Hour},
	}}
	resolver := NewResolver(players, WithProfiles(primaryProfile))

	stream, err := resolver.Resolve(t.Context(), "video")
	if err != nil {
		t.Fatal(err)
	}
	if stream.URL != opus.URL || stream.Profile != "PRIMARY" {
		t.Errorf("stream = %+v, want itag 251 from PRIMARY", stream)
	}
}

func TestResolvePicksTheSameFormatInAnyOrder(t *testing.T) {
	// Equal bitrates: the larger file wins, then the lower itag, whatever order they come in.
	small := innertube.Format{Itag: 251, MimeType: opus.MimeType, Bitrate: 141465, ContentLength: 1000, URL: "https://cdn/small"}
	large := innertube.Format{Itag: 338, MimeType: opus.MimeType, Bitrate: 141465, ContentLength: 2000, URL: "https://cdn/large"}
	twin := innertube.Format{Itag: 400, MimeType: opus.MimeType, Bitrate: 141465, ContentLength: 2000, URL: "https://cdn/twin"}
	orders := [][]innertube.Format{{small, large, twin}, {twin, large, small}, {large, twin, small}}
	for _, formats := range orders {
		players := &fakePlayers{players: map[string]innertube.Player{
			"PRIMARY": {Formats: formats, ExpiresIn: time.Hour},
		}}
		stream, err := NewResolver(players, WithProfiles(primaryProfile)).Resolve(t.Context(), "video")
		if err != nil {
			t.Fatal(err)
		}
		if stream.URL != large.URL {
			t.Fatalf("order %v picked %s, want the larger file with the lower itag", formats, stream.URL)
		}
	}
}

func TestResolveHonorsMimePreference(t *testing.T) {
	players := &fakePlayers{players: map[string]innertube.Player{
		"PRIMARY": {Formats: []innertube.Format{opus, aac}, ExpiresIn: time.Hour},
	}}
	resolver := NewResolver(players, WithProfiles(primaryProfile), WithMimePreference("audio/mp4"))

	stream, err := resolver.Resolve(t.Context(), "video")
	if err != nil {
		t.Fatal(err)
	}
	if stream.URL != aac.URL {
		t.Errorf("URL = %s, want AAC", stream.URL)
	}
}

func TestResolveFallsBackToNextProfile(t *testing.T) {
	players := &fakePlayers{
		errors: map[string]error{"PRIMARY": &innertube.PlayabilityError{Status: "LOGIN_REQUIRED"}},
		players: map[string]innertube.Player{
			"FALLBACK": {Formats: []innertube.Format{aac}, ExpiresIn: time.Hour},
		},
	}
	resolver := NewResolver(players, WithProfiles(primaryProfile, fallbackProfile))

	stream, err := resolver.Resolve(t.Context(), "video")
	if err != nil {
		t.Fatal(err)
	}
	if stream.Profile != "FALLBACK" {
		t.Errorf("profile = %s, want FALLBACK", stream.Profile)
	}
}

func TestResolveReportsEveryProfileFailure(t *testing.T) {
	players := &fakePlayers{
		errors: map[string]error{"PRIMARY": &innertube.PlayabilityError{Status: "LOGIN_REQUIRED"}},
		players: map[string]innertube.Player{
			"FALLBACK": {Formats: []innertube.Format{video}, ExpiresIn: time.Hour},
		},
	}
	resolver := NewResolver(players, WithProfiles(primaryProfile, fallbackProfile))

	_, err := resolver.Resolve(t.Context(), "video")

	var playabilityError *innertube.PlayabilityError
	if !errors.As(err, &playabilityError) || !errors.Is(err, ErrNoAudioFormat) {
		t.Errorf("err = %v, want both profile failures", err)
	}
}

func TestResolveCachesUntilExpiry(t *testing.T) {
	players := &fakePlayers{players: map[string]innertube.Player{
		"PRIMARY": {Formats: []innertube.Format{opus}, ExpiresIn: time.Hour},
	}}
	resolver := NewResolver(players, WithProfiles(primaryProfile))
	now := time.Date(2026, 10, 4, 12, 0, 0, 0, time.UTC)
	resolver.now = func() time.Time { return now }

	resolveOrFail(t, resolver)
	resolveOrFail(t, resolver)
	if len(players.calls) != 1 {
		t.Fatalf("player called %d times while fresh, want 1", len(players.calls))
	}

	now = now.Add(time.Hour - expiryMargin + time.Second)
	resolveOrFail(t, resolver)
	if len(players.calls) != 2 {
		t.Errorf("player called %d times after expiry, want 2", len(players.calls))
	}
}

func TestInvalidateForcesNewResolve(t *testing.T) {
	players := &fakePlayers{players: map[string]innertube.Player{
		"PRIMARY": {Formats: []innertube.Format{opus}, ExpiresIn: time.Hour},
	}}
	resolver := NewResolver(players, WithProfiles(primaryProfile))

	resolveOrFail(t, resolver)
	resolver.Invalidate("video")
	resolveOrFail(t, resolver)

	if len(players.calls) != 2 {
		t.Errorf("player called %d times, want 2", len(players.calls))
	}
}

var (
	opusTiny     = innertube.Format{Itag: 600, MimeType: `audio/webm; codecs="opus"`, Bitrate: 32000, URL: "https://cdn/600"}
	opusSaver    = innertube.Format{Itag: 249, MimeType: `audio/webm; codecs="opus"`, Bitrate: 56000, URL: "https://cdn/249"}
	aacSaver     = innertube.Format{Itag: 139, MimeType: `audio/mp4; codecs="mp4a.40.5"`, Bitrate: 49000, URL: "https://cdn/139"}
	allQualities = []innertube.Format{video, aac, opus, opusLow, opusSaver, opusTiny, aacSaver}
)

func TestDataSaverPicksTheSmallestFormatAboveTheFloor(t *testing.T) {
	players := &fakePlayers{players: map[string]innertube.Player{
		"PRIMARY": {Formats: allQualities, ExpiresIn: time.Hour},
	}}
	resolver := NewResolver(players, WithProfiles(primaryProfile))
	resolver.SetDataSaver(true)

	stream := resolveOrFailStream(t, resolver)
	if stream.URL != opusSaver.URL {
		t.Errorf("data saver picked %s, want itag 249 (the 32 kbit/s format is below the floor)", stream.URL)
	}
	if !resolver.DataSaver() {
		t.Error("DataSaver() = false after SetDataSaver(true)")
	}
}

func TestDataSaverFollowsTheMimePreferenceAndTheFloor(t *testing.T) {
	onlyAAC := &fakePlayers{players: map[string]innertube.Player{
		"PRIMARY": {Formats: []innertube.Format{aac, aacSaver}, ExpiresIn: time.Hour},
	}}
	resolver := NewResolver(onlyAAC, WithProfiles(primaryProfile))
	resolver.SetDataSaver(true)
	if stream := resolveOrFailStream(t, resolver); stream.URL != aacSaver.URL {
		t.Errorf("only AAC: picked %s, want itag 139", stream.URL)
	}

	// Nothing reaches the floor: the best of the container, as in normal mode.
	belowFloor := &fakePlayers{players: map[string]innertube.Player{
		"PRIMARY": {Formats: []innertube.Format{opusTiny, {Itag: 601, MimeType: opus.MimeType, Bitrate: 40000, URL: "https://cdn/601"}}, ExpiresIn: time.Hour},
	}}
	resolver = NewResolver(belowFloor, WithProfiles(primaryProfile))
	resolver.SetDataSaver(true)
	if stream := resolveOrFailStream(t, resolver); stream.URL != "https://cdn/601" {
		t.Errorf("all below the floor: picked %s, want the highest of them", stream.URL)
	}
}

func TestDataSaverPickDoesNotDependOnListOrder(t *testing.T) {
	small := innertube.Format{Itag: 249, MimeType: opus.MimeType, Bitrate: 56000, ContentLength: 1000, URL: "https://cdn/small"}
	large := innertube.Format{Itag: 338, MimeType: opus.MimeType, Bitrate: 56000, ContentLength: 2000, URL: "https://cdn/large"}
	for _, formats := range [][]innertube.Format{{small, large}, {large, small}} {
		players := &fakePlayers{players: map[string]innertube.Player{
			"PRIMARY": {Formats: formats, ExpiresIn: time.Hour},
		}}
		resolver := NewResolver(players, WithProfiles(primaryProfile))
		resolver.SetDataSaver(true)
		if stream := resolveOrFailStream(t, resolver); stream.URL != large.URL {
			t.Errorf("order %v picked %s, want the larger file", formats, stream.URL)
		}
	}
}

func TestDataSaverOnTheFormatsOfARealPlayerResponse(t *testing.T) {
	// The formats of testdata/player_visionos.json in innertube: no itag 249 is offered there.
	players := &fakePlayers{players: map[string]innertube.Player{
		"PRIMARY": {Formats: []innertube.Format{video, aac, opus, opusLow}, ExpiresIn: time.Hour},
	}}
	resolver := NewResolver(players, WithProfiles(primaryProfile))
	resolver.SetDataSaver(true)

	if stream := resolveOrFailStream(t, resolver); stream.URL != opusLow.URL {
		t.Errorf("picked %s, want itag 250", stream.URL)
	}
}

func TestStreamsOfBothModesStaySeparate(t *testing.T) {
	players := &fakePlayers{players: map[string]innertube.Player{
		"PRIMARY": {Formats: allQualities, ExpiresIn: time.Hour},
	}}
	resolver := NewResolver(players, WithProfiles(primaryProfile))

	best := resolveOrFailStream(t, resolver)
	resolver.SetDataSaver(true)
	saver := resolveOrFailStream(t, resolver)
	resolver.SetDataSaver(false)
	backToBest := resolveOrFailStream(t, resolver)

	if best.URL != opus.URL || saver.URL != opusSaver.URL || backToBest.URL != opus.URL {
		t.Errorf("urls = %s, %s, %s; want best, saver, best", best.URL, saver.URL, backToBest.URL)
	}
	if len(players.calls) != 2 {
		t.Errorf("player called %d times, want 2 (one per quality, then cached)", len(players.calls))
	}
}

func TestResolveBestIgnoresDataSaver(t *testing.T) {
	players := &fakePlayers{players: map[string]innertube.Player{
		"PRIMARY": {Formats: allQualities, ExpiresIn: time.Hour},
	}}
	resolver := NewResolver(players, WithProfiles(primaryProfile))
	resolver.SetDataSaver(true)

	saver := resolveOrFailStream(t, resolver)
	best, err := resolver.ResolveBest(t.Context(), "video")
	if err != nil {
		t.Fatal(err)
	}
	if saver.URL != opusSaver.URL || best.URL != opus.URL {
		t.Errorf("Resolve = %s, ResolveBest = %s; want itag 249 and 251", saver.URL, best.URL)
	}
}

func TestInvalidateDropsBothQualities(t *testing.T) {
	players := &fakePlayers{players: map[string]innertube.Player{
		"PRIMARY": {Formats: allQualities, ExpiresIn: time.Hour},
	}}
	resolver := NewResolver(players, WithProfiles(primaryProfile))
	resolveOrFailStream(t, resolver)
	resolver.SetDataSaver(true)
	resolveOrFailStream(t, resolver)

	resolver.Invalidate("video")
	resolveOrFailStream(t, resolver)
	resolver.SetDataSaver(false)
	resolveOrFailStream(t, resolver)

	if len(players.calls) != 4 {
		t.Errorf("player called %d times, want 4 (two before, both again after Invalidate)", len(players.calls))
	}
}

func TestLoudnessIsKnownInDataSaverMode(t *testing.T) {
	players := &fakePlayers{players: map[string]innertube.Player{
		"PRIMARY": {Formats: allQualities, ExpiresIn: time.Hour, Loudness: innertube.Loudness{LUFS: -16.2, Known: true}},
	}}
	resolver := NewResolver(players, WithProfiles(primaryProfile))
	resolver.SetDataSaver(true)

	gain := resolver.NormalizationGain(t.Context(), "video")
	if gain < 2.1 || gain > 2.3 {
		t.Errorf("gain = %v dB, want about +2.2", gain)
	}
}

func resolveOrFailStream(t *testing.T, resolver *Resolver) Stream {
	t.Helper()
	stream, err := resolver.Resolve(t.Context(), "video")
	if err != nil {
		t.Fatal(err)
	}
	return stream
}

func resolveOrFail(t *testing.T, resolver *Resolver) {
	t.Helper()
	if _, err := resolver.Resolve(t.Context(), "video"); err != nil {
		t.Fatal(err)
	}
}
