package stream

import (
	"context"
	"errors"
	"testing"
	"time"

	"github.com/letsmoe/drift/core/innertube"
)

type fakeUnavailableMemory struct {
	remembered map[string]string
	forgotten  []string
}

func (memory *fakeUnavailableMemory) RememberUnavailable(_ context.Context, videoID, reason string) error {
	if memory.remembered == nil {
		memory.remembered = map[string]string{}
	}
	memory.remembered[videoID] = reason
	return nil
}

func (memory *fakeUnavailableMemory) ForgetUnavailable(_ context.Context, videoID string) error {
	memory.forgotten = append(memory.forgotten, videoID)
	return nil
}

func refusal(status string) error {
	return &innertube.PlayabilityError{Profile: "PRIMARY", Status: status, Reason: "This video is not available"}
}

func TestResolveRemembersAVideoYouTubeRefuses(t *testing.T) {
	players := &fakePlayers{errors: map[string]error{"PRIMARY": refusal("UNPLAYABLE")}}
	memory := &fakeUnavailableMemory{}
	resolver := NewResolver(players, WithProfiles(primaryProfile))
	resolver.UseUnavailableMemory(memory)

	_, err := resolver.Resolve(t.Context(), "pScduAnSxEQ")

	if !errors.Is(err, ErrUnavailable) {
		t.Fatalf("err = %v, want it to match ErrUnavailable", err)
	}
	if memory.remembered["pScduAnSxEQ"] != "This video is not available" {
		t.Errorf("remembered = %v, want the video with YouTube's reason", memory.remembered)
	}
}

func TestResolveDoesNotRememberABotCheckOrANetworkError(t *testing.T) {
	failures := map[string]error{
		"bot check": refusal("LOGIN_REQUIRED"),
		"offline":   errors.New("connection refused"),
	}
	for name, failure := range failures {
		players := &fakePlayers{errors: map[string]error{"PRIMARY": failure}}
		memory := &fakeUnavailableMemory{}
		resolver := NewResolver(players, WithProfiles(primaryProfile))
		resolver.UseUnavailableMemory(memory)

		_, err := resolver.Resolve(t.Context(), "video")

		if errors.Is(err, ErrUnavailable) {
			t.Errorf("%s: err matches ErrUnavailable", name)
		}
		if len(memory.remembered) != 0 {
			t.Errorf("%s: remembered %v, want nothing", name, memory.remembered)
		}
	}
}

func TestResolveRemembersOnlyWhenEveryProfileRefuses(t *testing.T) {
	players := &fakePlayers{errors: map[string]error{
		"PRIMARY":  refusal("UNPLAYABLE"),
		"FALLBACK": refusal("LOGIN_REQUIRED"),
	}}
	memory := &fakeUnavailableMemory{}
	resolver := NewResolver(players, WithProfiles(primaryProfile, fallbackProfile))
	resolver.UseUnavailableMemory(memory)

	_, _ = resolver.Resolve(t.Context(), "video")

	if len(memory.remembered) != 0 {
		t.Errorf("remembered %v although the fallback only hit the bot check", memory.remembered)
	}
}

func TestAResolveThatWorksClearsTheNote(t *testing.T) {
	players := &fakePlayers{players: map[string]innertube.Player{
		"PRIMARY": {Formats: []innertube.Format{opus}, ExpiresIn: time.Hour},
	}}
	memory := &fakeUnavailableMemory{}
	resolver := NewResolver(players, WithProfiles(primaryProfile))
	resolver.UseUnavailableMemory(memory)

	if _, err := resolver.Resolve(t.Context(), "video"); err != nil {
		t.Fatal(err)
	}

	if len(memory.forgotten) != 1 || memory.forgotten[0] != "video" {
		t.Errorf("forgotten = %v, want the video", memory.forgotten)
	}
}
