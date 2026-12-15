package library

import "testing"

func TestLoudnessRoundTrip(t *testing.T) {
	library, _ := openTestLibrary(t)
	ctx := t.Context()

	_, found, err := library.RecallLoudness(ctx, "video")
	if err != nil || found {
		t.Fatalf("unknown loudness = found %v, error %v, want not found", found, err)
	}

	err = library.RememberLoudness(ctx, "video", -15.16)
	if err != nil {
		t.Fatal(err)
	}
	lufs, found, err := library.RecallLoudness(ctx, "video")
	if err != nil || !found || lufs != -15.16 {
		t.Fatalf("loudness = %v (found %v, error %v), want -15.16", lufs, found, err)
	}
}
