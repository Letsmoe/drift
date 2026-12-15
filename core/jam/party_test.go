package jam

import (
	"context"
	"errors"
	"io"
	"net/http"
	"testing"
	"time"
)

// offsetClock is a monotonic clock that reads a fixed amount ahead of another,
// like a phone that booted at a different time.
func offsetClock(offset time.Duration) Clock {
	return func() time.Duration { return MonotonicClock() + offset }
}

// startPartyJam hosts a jam and has a guest, whose clock is 90 s ahead of the
// host's, join it; the party speaker is on.
func startPartyJam(t *testing.T, hostOptions, guestOptions []Option) (host, guest *participant) {
	t.Helper()
	network := newFakeNetwork()
	host = newParticipant(t, network, hostOptions...)
	guest = newParticipant(t, network, append([]Option{WithClock(offsetClock(90 * time.Second))}, guestOptions...)...)
	if err := host.jam.Host("Hanna"); err != nil {
		t.Fatalf("Host: %v", err)
	}
	if err := guest.jam.Join(host.jam.State().JoinCode, "Mia"); err != nil {
		t.Fatalf("Join: %v", err)
	}
	waitFor(t, "guest connected", statusIs(guest.jam, StatusConnected))
	if err := host.jam.SetParty(true); err != nil {
		t.Fatalf("SetParty: %v", err)
	}
	waitFor(t, "guest knows the party is on", func() bool { return guest.jam.State().Party.Enabled })
	return host, guest
}

func TestGuestClockConvergesOnTheHostOverTheJamLink(t *testing.T) {
	host, guest := startPartyJam(t, nil, nil)
	_ = host
	waitFor(t, "clock synced", func() bool { return guest.jam.State().Party.Clock.Synced })
	// Let the warm-up bursts finish.
	waitFor(t, "four bursts", func() bool { return guest.jam.State().Party.Clock.Bursts >= 4 })

	guestNow := guest.jam.config.clock()
	hostNow := host.jam.config.clock()
	estimated := guest.jam.guest.estimator.HostTime(guestNow)
	difference := estimated - hostNow
	if difference < 0 {
		difference = -difference
	}
	t.Logf("loopback clock sync: error %v, uncertainty %.3f ms", difference, guest.jam.State().Party.Clock.UncertaintyMillis)
	if difference > time.Millisecond {
		t.Fatalf("guest estimates the host clock %v off, want within 1 ms", difference)
	}
}

func TestHostSeesHowWellEachGuestFollows(t *testing.T) {
	host, _ := startPartyJam(t, nil, nil)
	waitFor(t, "the guest's report reaches the host", func() bool {
		members := host.jam.State().Members
		return len(members) == 2 && members[1].Sync != nil && members[1].Sync.Synced
	})
	sync := host.jam.State().Members[1].Sync
	if sync.OffsetMillis > -89000 || sync.OffsetMillis < -91000 {
		t.Fatalf("reported offset = %.1f ms, want about -90000 (the guest's clock is 90 s ahead)", sync.OffsetMillis)
	}
	if sync.Quality < 0.5 {
		t.Fatalf("quality = %.2f on loopback, want a good one", sync.Quality)
	}
}

func TestHostSchedulesAndGuestsReceiveItInHostTime(t *testing.T) {
	host, guest := startPartyJam(t, nil, nil)
	waitFor(t, "clock synced", func() bool { return guest.jam.State().Party.Clock.Synced })
	before := host.jam.config.clock()
	if err := host.jam.PartyPlay(PartyPlayRequest{EntryID: 7, VideoID: "song", PositionSeconds: 12}); err != nil {
		t.Fatalf("PartyPlay: %v", err)
	}
	waitFor(t, "guest has the schedule", func() bool { return guest.jam.State().Party.Schedule != nil })

	schedule := guest.jam.State().Party.Schedule
	if schedule.EntryID != 7 || schedule.VideoID != "song" || !schedule.Playing || schedule.PositionSeconds != 12 {
		t.Fatalf("schedule = %+v", schedule)
	}
	lead := schedule.At() - before
	if lead < defaultEntryLead || lead > defaultEntryLead+200*time.Millisecond {
		t.Fatalf("a new entry starts %v ahead, want about %v", lead, defaultEntryLead)
	}
	// Both phones turn the host time into the same moment of true time.
	hostUntil := host.jam.PartyUntil(schedule.AtHostNanos)
	guestUntil := guest.jam.PartyUntil(schedule.AtHostNanos)
	difference := hostUntil - guestUntil
	if difference < 0 {
		difference = -difference
	}
	t.Logf("time to the start: host %v, guest %v", hostUntil, guestUntil)
	if difference > 2*time.Millisecond {
		t.Fatalf("host and guest disagree by %v on when the song starts", difference)
	}
}

func TestHostsOwnPhoneAndGuestsGetTheSameLoadDirective(t *testing.T) {
	host, guest := startPartyJam(t, nil, nil)
	waitFor(t, "clock synced", func() bool { return guest.jam.State().Party.Clock.Synced })
	if err := host.jam.PartyPlay(PartyPlayRequest{EntryID: 3, VideoID: "abc"}); err != nil {
		t.Fatalf("PartyPlay: %v", err)
	}
	waitFor(t, "guest has the schedule", func() bool { return guest.jam.State().Party.Schedule != nil })
	for name, person := range map[string]*participant{"host": host, "guest": guest} {
		directive := person.jam.PartyStep(PartyObservation{})
		if directive.Load == nil || directive.Load.EntryID != 3 || directive.Load.VideoID != "abc" {
			t.Fatalf("%s directive = %+v, want a load of entry 3", name, directive)
		}
	}
}

func TestPauseSeekAndResumeAreScheduledFromTheCurrentPosition(t *testing.T) {
	shortLeads := []Option{WithPartyLeads(100*time.Millisecond, 150*time.Millisecond)}
	host, guest := startPartyJam(t, shortLeads, nil)
	if err := host.jam.PartyPlay(PartyPlayRequest{EntryID: 1, VideoID: "a", PositionSeconds: 30}); err != nil {
		t.Fatalf("PartyPlay: %v", err)
	}
	time.Sleep(600 * time.Millisecond)
	if err := host.jam.PartyPause(); err != nil {
		t.Fatalf("PartyPause: %v", err)
	}
	waitFor(t, "guest has the pause", func() bool {
		schedule := guest.jam.State().Party.Schedule
		return schedule != nil && !schedule.Playing
	})
	paused := guest.jam.State().Party.Schedule
	// The song started at 30 s after 150 ms and is paused 100 ms after 600 ms: about 0.55 s in.
	if paused.PositionSeconds < 30.4 || paused.PositionSeconds > 30.9 {
		t.Fatalf("paused at %.2f s, want about 30.55", paused.PositionSeconds)
	}

	if err := host.jam.PartySeek(100); err != nil {
		t.Fatalf("PartySeek: %v", err)
	}
	if err := host.jam.PartyResume(); err != nil {
		t.Fatalf("PartyResume: %v", err)
	}
	waitFor(t, "guest has the resume", func() bool {
		schedule := guest.jam.State().Party.Schedule
		return schedule != nil && schedule.Playing && schedule.PositionSeconds == 100
	})
	if sequence := guest.jam.State().Party.Schedule.Sequence; sequence != 4 {
		t.Fatalf("sequence = %d, want 4 (play, pause, seek, resume)", sequence)
	}
}

func TestLateJoinerGetsTheScheduleInItsWelcome(t *testing.T) {
	network := newFakeNetwork()
	host := newParticipant(t, network)
	if err := host.jam.Host("Hanna"); err != nil {
		t.Fatalf("Host: %v", err)
	}
	if err := host.jam.SetParty(true); err != nil {
		t.Fatalf("SetParty: %v", err)
	}
	if err := host.jam.PartyPlay(PartyPlayRequest{EntryID: 4, VideoID: "x"}); err != nil {
		t.Fatalf("PartyPlay: %v", err)
	}
	late := newParticipant(t, network, WithClock(offsetClock(-30*time.Second)))
	if err := late.jam.Join(host.jam.State().JoinCode, "Late"); err != nil {
		t.Fatalf("Join: %v", err)
	}
	waitFor(t, "late guest connected", statusIs(late.jam, StatusConnected))
	party := late.jam.State().Party
	if !party.Enabled || party.Schedule == nil || party.Schedule.EntryID != 4 {
		t.Fatalf("party state of a late joiner = %+v", party)
	}
}

func TestPartyIsOffUntilTheHostTurnsItOn(t *testing.T) {
	host, guest := startJam(t)
	if err := host.jam.PartyPlay(PartyPlayRequest{EntryID: 1, VideoID: "a"}); !errors.Is(err, ErrPartyOff) {
		t.Fatalf("PartyPlay with the party off = %v, want ErrPartyOff", err)
	}
	if err := guest.jam.SetParty(true); !errors.Is(err, ErrNotHostingParty) {
		t.Fatalf("a guest turning the party on = %v, want ErrNotHostingParty", err)
	}
	if mode := host.jam.PartyStep(PartyObservation{}).Mode; mode != "off" {
		t.Fatalf("mode with the party off = %q", mode)
	}
	if guest.jam.State().Party.Enabled {
		t.Fatal("the guest sees the party on")
	}
}

func TestTurningThePartyOffClearsTheSchedule(t *testing.T) {
	host, guest := startPartyJam(t, nil, nil)
	if err := host.jam.PartyPlay(PartyPlayRequest{EntryID: 1, VideoID: "a"}); err != nil {
		t.Fatalf("PartyPlay: %v", err)
	}
	waitFor(t, "guest has the schedule", func() bool { return guest.jam.State().Party.Schedule != nil })
	if err := host.jam.SetParty(false); err != nil {
		t.Fatalf("SetParty(false): %v", err)
	}
	waitFor(t, "guest sees the party off", func() bool { return !guest.jam.State().Party.Enabled })
	if guest.jam.State().Party.Schedule != nil {
		t.Fatal("the schedule outlived the party")
	}
}

func TestAnyoneCanStartATickTestAndEveryoneHearsIt(t *testing.T) {
	host, guest := startPartyJam(t, nil, nil)
	if err := guest.jam.RequestTick(); err != nil {
		t.Fatalf("RequestTick: %v", err)
	}
	waitFor(t, "both have the tick", func() bool {
		return host.jam.State().Party.Tick != nil && guest.jam.State().Party.Tick != nil
	})
	hostTick, guestTick := host.jam.State().Party.Tick, guest.jam.State().Party.Tick
	if hostTick.Sequence != guestTick.Sequence || hostTick.AtHostNanos != guestTick.AtHostNanos || hostTick.Count == 0 {
		t.Fatalf("ticks differ: host %+v, guest %+v", hostTick, guestTick)
	}
}

func audioHandlerReplying(body string) http.Handler {
	return http.HandlerFunc(func(writer http.ResponseWriter, _ *http.Request) {
		_, _ = writer.Write([]byte(body))
	})
}

func fetch(t *testing.T, address string) (int, string) {
	t.Helper()
	request, err := http.NewRequestWithContext(t.Context(), http.MethodGet, address, nil)
	if err != nil {
		t.Fatalf("build request: %v", err)
	}
	response, err := http.DefaultClient.Do(request)
	if err != nil {
		t.Fatalf("GET %s: %v", address, err)
	}
	defer func() { _ = response.Body.Close() }()
	body, err := io.ReadAll(response.Body)
	if err != nil {
		t.Fatalf("read body: %v", err)
	}
	return response.StatusCode, string(body)
}

func probeReturning(identity AudioIdentity, err error) AudioProbe {
	return func(context.Context, string) (AudioIdentity, error) { return identity, err }
}

func TestGuestPlaysItsOwnAudioOnlyWhenItMatchesTheHostsFile(t *testing.T) {
	hostFile := AudioIdentity{MimeType: "audio/webm", Bitrate: 160000, ContentLength: 5000}
	otherFile := AudioIdentity{MimeType: "audio/mp4", Bitrate: 128000, ContentLength: 4000}
	hostOptions := []Option{WithAudioProbe(probeReturning(hostFile, nil)), WithAudioHandler(audioHandlerReplying("host-audio"))}

	cases := []struct {
		name     string
		probe    AudioProbe
		fromHost bool
	}{
		{"same file", probeReturning(hostFile, nil), false},
		{"another format", probeReturning(otherFile, nil), true},
		{"cannot resolve", probeReturning(AudioIdentity{}, errors.New("offline")), true},
	}
	for _, testCase := range cases {
		t.Run(testCase.name, func(t *testing.T) {
			host, guest := startPartyJam(t, hostOptions, []Option{WithAudioProbe(testCase.probe)})
			if err := host.jam.PartyPlay(PartyPlayRequest{EntryID: 1, VideoID: "song"}); err != nil {
				t.Fatalf("PartyPlay: %v", err)
			}
			waitFor(t, "guest has the schedule", func() bool { return guest.jam.State().Party.Schedule != nil })
			source := guest.jam.PartyAudioSource(context.Background(), "song")
			if source.FromHost != testCase.fromHost {
				t.Fatalf("source = %+v, want fromHost=%v", source, testCase.fromHost)
			}
			if !testCase.fromHost {
				return
			}
			status, body := fetch(t, source.URL)
			if status != http.StatusOK || body != "host-audio" {
				t.Fatalf("host audio = %d %q", status, body)
			}
		})
	}
}

func TestHostAudioNeedsAGuestsToken(t *testing.T) {
	hostOptions := []Option{WithAudioHandler(audioHandlerReplying("host-audio"))}
	host, _ := startPartyJam(t, hostOptions, nil)
	address := "http://" + host.jam.State().Address + "/stream/song"
	if status, _ := fetch(t, address); status != http.StatusForbidden {
		t.Fatalf("without a token: status %d, want 403", status)
	}
	if status, _ := fetch(t, address+"?token=guess"); status != http.StatusForbidden {
		t.Fatalf("with a wrong token: status %d, want 403", status)
	}
}
