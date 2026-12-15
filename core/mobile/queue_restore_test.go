package mobile

import (
	"testing"

	"github.com/letsmoe/drift/core/queue"
)

type restoreResult struct {
	State           queue.State `json:"state"`
	Restored        bool        `json:"restored"`
	PositionSeconds int         `json:"positionSeconds"`
}

func openCoreIn(t *testing.T, directory string) *Core {
	t.Helper()
	core, err := Open(directory, &recordingListener{})
	if err != nil {
		t.Fatalf("Open: %v", err)
	}
	t.Cleanup(core.Close)
	return core
}

func TestRestoreQueueBringsBackQueueAndPosition(t *testing.T) {
	directory := t.TempDir()
	first := openCoreIn(t, directory)
	played, err := first.QueuePlay(twoTracksJSON, "song", 1, "album:x")
	if err != nil {
		t.Fatal(err)
	}
	playedState := decodeInto[queue.State](t, played)
	current := playedState.Entries[playedState.Index]
	err = first.SaveQueuePosition(current.ID, 42)
	if err != nil {
		t.Fatal(err)
	}
	first.Close()

	second := openCoreIn(t, directory)
	encoded, err := second.RestoreQueue()
	if err != nil {
		t.Fatal(err)
	}
	result := decodeInto[restoreResult](t, encoded)
	if !result.Restored || len(result.State.Entries) != 2 || result.State.Index != 1 {
		t.Fatalf("result = %s", encoded)
	}
	if result.State.Context != "album:x" || result.State.Entries[1].ID != current.ID {
		t.Fatalf("restored queue differs: %s", encoded)
	}
	if result.PositionSeconds != 42 {
		t.Fatalf("position = %d, want 42", result.PositionSeconds)
	}
	if decodeInto[queue.State](t, second.QueueState()).Index != 1 {
		t.Fatal("the core's queue was not restored")
	}
}

func TestRestoreQueueDropsTheLoopbackCoverOfTheEarlierRun(t *testing.T) {
	directory := t.TempDir()
	first := openCoreIn(t, directory)
	_, err := first.QueuePlay(`[{"videoId":"vid1","title":"One","thumbnails":[{"url":"http://127.0.0.1:43399/cover/vid1"}]}]`, "song", 0, "test")
	if err != nil {
		t.Fatal(err)
	}
	first.Close()

	second := openCoreIn(t, directory)
	encoded, err := second.RestoreQueue()
	if err != nil {
		t.Fatal(err)
	}

	result := decodeInto[restoreResult](t, encoded)
	thumbnails := result.State.Entries[0].Track.Thumbnails
	if len(thumbnails) != 1 || thumbnails[0].URL != "https://i.ytimg.com/vi/vid1/hqdefault.jpg" {
		t.Fatalf("thumbnails = %v", thumbnails)
	}
}

func TestRestoreQueueIgnoresThePositionOfAnotherEntry(t *testing.T) {
	directory := t.TempDir()
	first := openCoreIn(t, directory)
	_, err := first.QueuePlay(twoTracksJSON, "song", 0, "test")
	if err != nil {
		t.Fatal(err)
	}
	err = first.SaveQueuePosition(9999, 30)
	if err != nil {
		t.Fatal(err)
	}
	first.Close()

	second := openCoreIn(t, directory)
	encoded, err := second.RestoreQueue()
	if err != nil {
		t.Fatal(err)
	}
	result := decodeInto[restoreResult](t, encoded)
	if !result.Restored || result.PositionSeconds != 0 {
		t.Fatalf("result = %s", encoded)
	}
}

func TestRestoreQueueLeavesALiveQueueAlone(t *testing.T) {
	directory := t.TempDir()
	core := openCoreIn(t, directory)
	_, err := core.QueuePlay(twoTracksJSON, "song", 0, "test")
	if err != nil {
		t.Fatal(err)
	}
	encoded, err := core.RestoreQueue()
	if err != nil {
		t.Fatal(err)
	}
	result := decodeInto[restoreResult](t, encoded)
	if result.Restored || len(result.State.Entries) != 2 {
		t.Fatalf("result = %s", encoded)
	}
}

func TestRestoreQueueWithNothingSavedIsEmpty(t *testing.T) {
	core := openCoreIn(t, t.TempDir())
	encoded, err := core.RestoreQueue()
	if err != nil {
		t.Fatal(err)
	}
	result := decodeInto[restoreResult](t, encoded)
	if result.Restored || len(result.State.Entries) != 0 {
		t.Fatalf("result = %s", encoded)
	}
}

// Clearing keeps the playing entry, so the saved queue must be the cleared one, not the full one.
func TestRestoreQueueFollowsTheLatestChange(t *testing.T) {
	directory := t.TempDir()
	first := openCoreIn(t, directory)
	_, err := first.QueuePlay(twoTracksJSON, "song", 0, "test")
	if err != nil {
		t.Fatal(err)
	}
	first.QueueClear()
	first.Close()

	second := openCoreIn(t, directory)
	encoded, err := second.RestoreQueue()
	if err != nil {
		t.Fatal(err)
	}
	result := decodeInto[restoreResult](t, encoded)
	if !result.Restored || len(result.State.Entries) != 1 {
		t.Fatalf("the queue before the change came back: %s", encoded)
	}
}
