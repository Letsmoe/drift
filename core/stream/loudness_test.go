package stream

import (
	"context"
	"errors"
	"math"
	"testing"
	"time"

	"github.com/letsmoe/drift/core/innertube"
)

func TestGainDecibels(t *testing.T) {
	cases := []struct {
		name string
		lufs float64
		want float64
	}{
		{"on target", -14, 0},
		{"slightly quiet", -15.16, 1.16},
		{"loud master", -8.29, -5.71},
		{"very quiet is capped at the boost limit", -30, MaxBoostDecibels},
		{"just inside the boost limit", -19.9, 5.9},
		{"absurdly loud is capped at the cut limit", 10, MaxCutDecibels},
	}
	for _, testCase := range cases {
		got := GainDecibels(testCase.lufs)
		if math.Abs(got-testCase.want) > 1e-9 {
			t.Errorf("%s: GainDecibels(%v) = %v, want %v", testCase.name, testCase.lufs, got, testCase.want)
		}
	}
}

type fakeLoudnessMemory struct {
	values map[string]float64
	failOn error
}

func (memory *fakeLoudnessMemory) RememberLoudness(_ context.Context, videoID string, lufs float64) error {
	memory.values[videoID] = lufs
	return nil
}

func (memory *fakeLoudnessMemory) RecallLoudness(_ context.Context, videoID string) (float64, bool, error) {
	if memory.failOn != nil {
		return 0, false, memory.failOn
	}
	lufs, found := memory.values[videoID]
	return lufs, found, nil
}

func loudPlayers(lufs float64) *fakePlayers {
	return &fakePlayers{players: map[string]innertube.Player{
		"PRIMARY": {
			Formats:   []innertube.Format{opus},
			ExpiresIn: time.Hour,
			Loudness:  innertube.Loudness{LUFS: lufs, Known: true},
		},
	}}
}

func TestResolveRemembersLoudness(t *testing.T) {
	memory := &fakeLoudnessMemory{values: map[string]float64{}}
	resolver := NewResolver(loudPlayers(-16), WithProfiles(primaryProfile))
	resolver.UseLoudnessMemory(memory)

	_, err := resolver.Resolve(t.Context(), "video")
	if err != nil {
		t.Fatal(err)
	}

	if memory.values["video"] != -16 {
		t.Errorf("remembered = %v, want -16", memory.values)
	}
}

func TestNormalizationGainReadsMemoryBeforeResolving(t *testing.T) {
	players := loudPlayers(-20)
	memory := &fakeLoudnessMemory{values: map[string]float64{"video": -10}}
	resolver := NewResolver(players, WithProfiles(primaryProfile))
	resolver.UseLoudnessMemory(memory)

	gain := resolver.NormalizationGain(t.Context(), "video")

	if gain != -4 {
		t.Errorf("gain = %v, want -4", gain)
	}
	if len(players.calls) != 0 {
		t.Errorf("player calls = %v, want none: the remembered value is enough", players.calls)
	}
}

func TestNormalizationGainResolvesWithoutMemory(t *testing.T) {
	resolver := NewResolver(loudPlayers(-16), WithProfiles(primaryProfile))

	gain := resolver.NormalizationGain(t.Context(), "video")

	if math.Abs(gain-2) > 1e-9 {
		t.Errorf("gain = %v, want 2", gain)
	}
}

func TestNormalizationGainIsZeroWhenNothingIsKnown(t *testing.T) {
	unmeasured := &fakePlayers{players: map[string]innertube.Player{
		"PRIMARY": {Formats: []innertube.Format{opus}, ExpiresIn: time.Hour},
	}}
	failing := &fakePlayers{errors: map[string]error{"PRIMARY": errors.New("offline")}}

	for name, players := range map[string]*fakePlayers{"unmeasured": unmeasured, "offline": failing} {
		resolver := NewResolver(players, WithProfiles(primaryProfile))
		resolver.UseLoudnessMemory(&fakeLoudnessMemory{values: map[string]float64{}, failOn: errors.New("broken")})
		if gain := resolver.NormalizationGain(t.Context(), "video"); gain != 0 {
			t.Errorf("%s: gain = %v, want 0", name, gain)
		}
	}
}
