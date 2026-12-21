package library

import (
	"path/filepath"
	"testing"
	"time"
)

func recordUnavailableChanges(library *Library) *[]Change {
	changes := &[]Change{}
	library.OnChange(func(change Change) {
		if change.Kind == ChangeUnavailable {
			*changes = append(*changes, change)
		}
	})
	return changes
}

func TestAnUnavailableVideoIsRemembered(t *testing.T) {
	library, _ := openTestLibrary(t)
	ctx := t.Context()
	changes := recordUnavailableChanges(library)

	if library.IsUnavailable("pScduAnSxEQ") {
		t.Fatal("a video nobody refused counts as unavailable")
	}
	if err := library.RememberUnavailable(ctx, "pScduAnSxEQ", "This video is not available"); err != nil {
		t.Fatal(err)
	}

	if !library.IsUnavailable("pScduAnSxEQ") {
		t.Error("the refused video is not unavailable")
	}
	if library.IsUnavailable("other") {
		t.Error("another video is unavailable")
	}
	videoIDs, err := library.UnavailableVideoIDs()
	if err != nil || len(videoIDs) != 1 || videoIDs[0] != "pScduAnSxEQ" {
		t.Errorf("videoIDs = %v, err %v", videoIDs, err)
	}
	if len(*changes) != 1 || (*changes)[0].ID != "pScduAnSxEQ" {
		t.Errorf("changes = %v, want one for the video", *changes)
	}
}

func TestRefusingAgainIsNoChange(t *testing.T) {
	library, clock := openTestLibrary(t)
	ctx := t.Context()
	changes := recordUnavailableChanges(library)

	_ = library.RememberUnavailable(ctx, "abc", "first")
	clock.advance(time.Hour)
	_ = library.RememberUnavailable(ctx, "abc", "second")

	if len(*changes) != 1 {
		t.Errorf("changes = %d, want 1: the video was unavailable both times", len(*changes))
	}
}

func TestAnUnavailableVideoIsTriedAgainAfterAWeek(t *testing.T) {
	library, clock := openTestLibrary(t)
	ctx := t.Context()
	_ = library.RememberUnavailable(ctx, "abc", "refused")

	clock.advance(unavailableTTL - time.Hour)
	if !library.IsUnavailable("abc") {
		t.Error("the refusal expired early")
	}
	clock.advance(2 * time.Hour)
	if library.IsUnavailable("abc") {
		t.Error("the refusal was still believed after the week")
	}
	videoIDs, _ := library.UnavailableVideoIDs()
	if len(videoIDs) != 0 {
		t.Errorf("videoIDs = %v, want none after expiry", videoIDs)
	}
}

func TestAnExpiredRefusalReportsAgainWhenRepeated(t *testing.T) {
	library, clock := openTestLibrary(t)
	ctx := t.Context()
	changes := recordUnavailableChanges(library)

	_ = library.RememberUnavailable(ctx, "abc", "refused")
	clock.advance(unavailableTTL + time.Hour)
	_ = library.RememberUnavailable(ctx, "abc", "refused")

	if len(*changes) != 2 {
		t.Errorf("changes = %d, want 2: the video became unavailable again", len(*changes))
	}
	if !library.IsUnavailable("abc") {
		t.Error("the repeated refusal is not believed")
	}
}

func TestASuccessfulResolveClearsTheRefusal(t *testing.T) {
	library, _ := openTestLibrary(t)
	ctx := t.Context()
	changes := recordUnavailableChanges(library)
	_ = library.RememberUnavailable(ctx, "abc", "refused")

	if err := library.ForgetUnavailable(ctx, "abc"); err != nil {
		t.Fatal(err)
	}
	if library.IsUnavailable("abc") {
		t.Error("the video is still unavailable")
	}
	if len(*changes) != 2 {
		t.Errorf("changes = %d, want 2 (refused, then cleared)", len(*changes))
	}

	// Forgetting a video that was never refused changes nothing.
	if err := library.ForgetUnavailable(ctx, "never-refused"); err != nil {
		t.Fatal(err)
	}
	if len(*changes) != 2 {
		t.Errorf("changes = %d after forgetting an unknown video, want 2", len(*changes))
	}
}

func TestRefusalsSurviveReopeningTheLibrary(t *testing.T) {
	ctx := t.Context()
	path := filepath.Join(t.TempDir(), "library.db")
	first, err := Open(ctx, path)
	if err != nil {
		t.Fatal(err)
	}
	if err = first.RememberUnavailable(ctx, "abc", "refused"); err != nil {
		t.Fatal(err)
	}
	if err = first.Close(); err != nil {
		t.Fatal(err)
	}

	reopened, err := Open(ctx, path)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { _ = reopened.Close() })

	if !reopened.IsUnavailable("abc") {
		t.Error("the refusal was lost on reopening")
	}
}
