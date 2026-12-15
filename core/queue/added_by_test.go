package queue

import (
	"testing"

	"github.com/letsmoe/drift/core/music"
)

func TestAddFromRemembersWhoQueuedTheEntries(t *testing.T) {
	queue := newTestQueue()
	queue.Play(tracksNamed("a"), music.ItemKindSong, 0, "")
	queue.Add(tracksNamed("b"))
	state := queue.AddFrom(tracksNamed("c", "d"), "Mia")

	assertOrder(t, state, 0, "a", "b", "c", "d")
	wantAddedBy := []string{"", "", "Mia", "Mia"}
	for position, entry := range state.Entries {
		if entry.AddedBy != wantAddedBy[position] {
			t.Fatalf("entry %d addedBy = %q, want %q", position, entry.AddedBy, wantAddedBy[position])
		}
	}
}

func TestAddedByStaysWhenAnEntryMoves(t *testing.T) {
	queue := newTestQueue()
	queue.Play(tracksNamed("a", "b"), music.ItemKindSong, 0, "")
	state := queue.AddFrom(tracksNamed("c"), "Mia")
	state = queue.Move(state.Entries[2].ID, 1)

	if state.Entries[1].Track.VideoID != "c" || state.Entries[1].AddedBy != "Mia" {
		t.Fatalf("moved entry = %+v", state.Entries[1])
	}
}
