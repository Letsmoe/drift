package mobile

import (
	"testing"

	"github.com/letsmoe/drift/core/recommend"
)

func readSteering(t *testing.T, core *Core) recommend.Steering {
	t.Helper()
	encoded, err := core.RecommendationSteering()
	if err != nil {
		t.Fatal(err)
	}
	return decodeInto[recommend.Steering](t, encoded)
}

func TestRecommendationSteeringRoundTrip(t *testing.T) {
	core, _ := openTestCore(t)
	if steering := readSteering(t, core); steering != (recommend.Steering{}) {
		t.Fatalf("default steering = %+v, want neutral", steering)
	}

	err := core.SetRecommendationSteering(0.5, -2)
	if err != nil {
		t.Fatal(err)
	}
	want := recommend.Steering{Novelty: 0.5, Energy: -1}
	if steering := readSteering(t, core); steering != want {
		t.Fatalf("steering = %+v, want %+v (out of range values clamp)", steering, want)
	}
}

func TestRecommendationSteeringSurvivesReopening(t *testing.T) {
	directory := t.TempDir()
	core, err := Open(directory, &recordingListener{})
	if err != nil {
		t.Fatal(err)
	}
	err = core.SetRecommendationSteering(-1, 0.75)
	if err != nil {
		t.Fatal(err)
	}
	core.Close()

	reopened, err := Open(directory, &recordingListener{})
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(reopened.Close)
	want := recommend.Steering{Novelty: -1, Energy: 0.75}
	if steering := readSteering(t, reopened); steering != want {
		t.Fatalf("steering after reopening = %+v, want %+v", steering, want)
	}
}
