package queue

import (
	"math/rand/v2"
	"testing"

	"github.com/letsmoe/drift/core/music"
)

func newQueueWithUnavailable(unavailable map[string]bool) *Queue {
	return New(
		WithRandom(rand.New(rand.NewPCG(1, 2))),
		WithUnavailable(func(videoID string) bool { return unavailable[videoID] }),
	)
}

func TestNextAndAdvanceStepOverUnavailableEntries(t *testing.T) {
	queue := newQueueWithUnavailable(map[string]bool{"b": true, "c": true})
	queue.Play(tracksNamed("a", "b", "c", "d"), music.ItemKindSong, 0, "album:x")

	state, ok := queue.Next()
	if !ok {
		t.Fatal("Next found nothing")
	}
	assertOrder(t, state, 3, "a", "b", "c", "d")

	queue.Jump(state.Entries[0].ID)
	state, ok = queue.Advance()
	if !ok {
		t.Fatal("Advance found nothing")
	}
	assertOrder(t, state, 3, "a", "b", "c", "d")
}

func TestPreviousStepsOverUnavailableEntries(t *testing.T) {
	queue := newQueueWithUnavailable(map[string]bool{"b": true, "c": true})
	queue.Play(tracksNamed("a", "b", "c", "d"), music.ItemKindSong, 3, "")

	assertOrder(t, queue.Previous(), 0, "a", "b", "c", "d")
}

func TestNextStaysWhenEverythingAfterIsUnavailable(t *testing.T) {
	queue := newQueueWithUnavailable(map[string]bool{"b": true})
	queue.Play(tracksNamed("a", "b"), music.ItemKindSong, 0, "")

	state, ok := queue.Next()
	if ok {
		t.Fatal("Next moved onto an unavailable entry")
	}
	assertOrder(t, state, 0, "a", "b")
}

func TestPlayAndJumpStillTryAnUnavailableEntry(t *testing.T) {
	queue := newQueueWithUnavailable(map[string]bool{"b": true})

	state := queue.Play(tracksNamed("a", "b", "c"), music.ItemKindSong, 1, "search")
	assertOrder(t, state, 1, "a", "b", "c")
	if !state.Entries[1].Unavailable || state.Entries[0].Unavailable {
		t.Fatalf("unavailable marks = %v %v %v", state.Entries[0].Unavailable, state.Entries[1].Unavailable, state.Entries[2].Unavailable)
	}

	queue.Jump(state.Entries[0].ID)
	state = queue.Jump(state.Entries[1].ID)
	assertOrder(t, state, 1, "a", "b", "c")
}

func TestAVideoThatPlaysAgainIsNoLongerSkipped(t *testing.T) {
	unavailable := map[string]bool{"b": true}
	queue := newQueueWithUnavailable(unavailable)
	queue.Play(tracksNamed("a", "b", "c"), music.ItemKindSong, 0, "")

	delete(unavailable, "b")
	state, ok := queue.Next()

	if !ok {
		t.Fatal("Next found nothing")
	}
	assertOrder(t, state, 1, "a", "b", "c")
}

func TestEpisodesAreNeverUnavailable(t *testing.T) {
	queue := newQueueWithUnavailable(map[string]bool{"b": true})
	state := queue.Play(tracksNamed("a", "b"), music.ItemKindEpisode, 0, "podcast")

	if state.Entries[1].Unavailable {
		t.Fatal("an episode counts as unavailable")
	}
}

func TestApplyUnavailableDropsUpcomingSuggestionsButKeepsTheUsersEntries(t *testing.T) {
	unavailable := map[string]bool{}
	extender := newFakeExtender("r1", "r2")
	changes := make(chan State, 20)
	queue := New(
		WithRandom(rand.New(rand.NewPCG(1, 2))),
		WithExtender(extender),
		WithUnavailable(func(videoID string) bool { return unavailable[videoID] }),
		WithOnChange(func(state State) { changes <- state }),
	)
	queue.Play(tracksNamed("a", "b"), music.ItemKindSong, 0, "search")
	waitFor(t, extender.requests)
	waitForChange(t, changes, hasAutoplayEntries)

	extender.result = nil
	unavailable["b"] = true
	unavailable["r1"] = true
	state := queue.ApplyUnavailable()

	assertOrder(t, state, 0, "a", "b", "r2")
	if !state.Entries[1].Unavailable {
		t.Fatal("the user's unavailable entry lost its mark")
	}
}
