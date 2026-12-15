package queue

import (
	"math/rand/v2"
	"testing"

	"github.com/letsmoe/drift/core/music"
)

func newHidingQueue(hidden map[string]bool) *Queue {
	return New(
		WithRandom(rand.New(rand.NewPCG(1, 2))),
		WithHidden(func(track music.Track) bool { return hidden[track.VideoID] }),
	)
}

func TestNextAndAdvanceStepOverHiddenEntries(t *testing.T) {
	queue := newHidingQueue(map[string]bool{"b": true, "c": true})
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

func TestNextStaysWhenEverythingAfterIsHidden(t *testing.T) {
	queue := newHidingQueue(map[string]bool{"b": true})
	queue.Play(tracksNamed("a", "b"), music.ItemKindSong, 0, "")

	state, ok := queue.Next()
	if ok {
		t.Fatal("Next moved onto a hidden entry")
	}
	assertOrder(t, state, 0, "a", "b")
}

func TestPreviousStepsOverHiddenEntries(t *testing.T) {
	queue := newHidingQueue(map[string]bool{"b": true, "c": true})
	queue.Play(tracksNamed("a", "b", "c", "d"), music.ItemKindSong, 3, "")

	assertOrder(t, queue.Previous(), 0, "a", "b", "c", "d")
	assertOrder(t, queue.Previous(), 0, "a", "b", "c", "d")
}

func TestRepeatAllWrapsPastHiddenEntriesAndStopsWhenAllAreHidden(t *testing.T) {
	hidden := map[string]bool{"a": true}
	queue := newHidingQueue(hidden)
	queue.Play(tracksNamed("a", "b"), music.ItemKindSong, 1, "")
	queue.SetRepeat(RepeatAll)

	state, ok := queue.Next()
	if !ok || state.Index != 1 {
		t.Fatalf("Next wrapped to %d, %v; want the only playable entry, b", state.Index, ok)
	}

	hidden["b"] = true
	if _, ok = queue.Next(); ok {
		t.Fatal("Next found a track when every entry is hidden")
	}
}

func TestPlayAndJumpStartHiddenEntriesOnPurpose(t *testing.T) {
	queue := newHidingQueue(map[string]bool{"b": true})

	state := queue.Play(tracksNamed("a", "b", "c"), music.ItemKindSong, 1, "search")
	assertOrder(t, state, 1, "a", "b", "c")
	if !state.Entries[1].Hidden {
		t.Fatal("the hidden entry is not marked in the state")
	}

	queue.Jump(state.Entries[0].ID)
	state = queue.Jump(state.Entries[1].ID)
	assertOrder(t, state, 1, "a", "b", "c")
}

func TestEpisodesAreNeverHidden(t *testing.T) {
	queue := newHidingQueue(map[string]bool{"b": true})
	state := queue.Play(tracksNamed("a", "b"), music.ItemKindEpisode, 0, "podcast")

	if state.Entries[1].Hidden {
		t.Fatal("an episode counts as hidden")
	}
}

func TestApplyHiddenDropsUpcomingSuggestionsButKeepsTheUsersEntries(t *testing.T) {
	hidden := map[string]bool{}
	extender := newFakeExtender("r1", "r2")
	changes := make(chan State, 20)
	queue := New(
		WithRandom(rand.New(rand.NewPCG(1, 2))),
		WithExtender(extender),
		WithHidden(func(track music.Track) bool { return hidden[track.VideoID] }),
		WithOnChange(func(state State) { changes <- state }),
	)
	queue.Play(tracksNamed("a", "b"), music.ItemKindSong, 0, "search")
	waitFor(t, extender.requests)
	waitForChange(t, changes, hasAutoplayEntries)

	extender.result = nil
	hidden["b"] = true
	hidden["r1"] = true
	state := queue.ApplyHidden()

	assertOrder(t, state, 0, "a", "b", "r2")
	if !state.Entries[1].Hidden {
		t.Fatal("the user's hidden entry lost its mark")
	}
}
