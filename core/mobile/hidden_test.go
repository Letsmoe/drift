package mobile

import (
	"testing"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/queue"
)

const hiddenTracksJSON = `[
	{"videoId":"a","title":"A","artists":[{"name":"Fine","id":"UCfine"}]},
	{"videoId":"b","title":"B","artists":[{"name":"Fine","id":"UCfine"}]},
	{"videoId":"c","title":"C","artists":[{"name":"Hidden","id":"UChidden"}]},
	{"videoId":"d","title":"D","artists":[{"name":"Fine","id":"UCfine"}]}
]`

func readHiddenItems(t *testing.T, core *Core) library.HiddenItems {
	t.Helper()
	encoded, err := core.HiddenItems()
	if err != nil {
		t.Fatal(err)
	}
	return decodeInto[library.HiddenItems](t, encoded)
}

func TestHideAndUnhideSongsAndArtists(t *testing.T) {
	core, _ := openTestCore(t)

	err := core.HideSong(`{"videoId":"a","title":"A","artists":[{"name":"Fine","id":"UCfine"}]}`)
	if err != nil {
		t.Fatal(err)
	}
	err = core.HideArtist("UChidden", "Hidden")
	if err != nil {
		t.Fatal(err)
	}

	items := readHiddenItems(t, core)
	if len(items.Songs) != 1 || items.Songs[0].Track.VideoID != "a" || items.Songs[0].Track.Artists[0].Name != "Fine" {
		t.Fatalf("songs = %+v, want A with its artist", items.Songs)
	}
	if len(items.Artists) != 1 || items.Artists[0].ID != "UChidden" {
		t.Fatalf("artists = %+v", items.Artists)
	}

	if err = core.UnhideSong("a"); err != nil {
		t.Fatal(err)
	}
	if err = core.UnhideArtist("UChidden"); err != nil {
		t.Fatal(err)
	}
	items = readHiddenItems(t, core)
	if len(items.Songs) != 0 || len(items.Artists) != 0 {
		t.Fatalf("hidden after unhiding = %+v", items)
	}
}

func TestHiddenSongsAreSkippedByTheQueueButPlayWhenChosen(t *testing.T) {
	core, _ := openTestCore(t)
	if err := core.HideSong(`{"videoId":"b","title":"B"}`); err != nil {
		t.Fatal(err)
	}
	if err := core.HideArtist("UChidden", "Hidden"); err != nil {
		t.Fatal(err)
	}

	encoded, err := core.QueuePlay(hiddenTracksJSON, "song", 0, "album:x")
	if err != nil {
		t.Fatal(err)
	}
	state := decodeInto[queue.State](t, encoded)
	if !state.Entries[1].Hidden || !state.Entries[2].Hidden || state.Entries[3].Hidden {
		t.Fatalf("hidden flags = %v %v %v", state.Entries[1].Hidden, state.Entries[2].Hidden, state.Entries[3].Hidden)
	}

	step := decodeInto[queueStep](t, core.QueueNext())
	if !step.Moved || step.State.Index != 3 {
		t.Fatalf("Next landed on %d, want the first song that is not hidden (3)", step.State.Index)
	}

	state = decodeInto[queue.State](t, core.QueueJump(state.Entries[1].ID))
	if state.Index != 1 {
		t.Fatalf("jumping to a hidden entry landed on %d", state.Index)
	}
}

func TestHidingMarksTheQueueAtOnce(t *testing.T) {
	core, listener := openTestCore(t)
	if _, err := core.QueuePlay(hiddenTracksJSON, "song", 0, ""); err != nil {
		t.Fatal(err)
	}

	if err := core.HideSong(`{"videoId":"d","title":"D"}`); err != nil {
		t.Fatal(err)
	}

	state := decodeInto[queue.State](t, core.QueueState())
	if !state.Entries[3].Hidden {
		t.Fatal("the queue does not know the song is hidden")
	}
	announced := decodeInto[queue.State](t, listener.lastState())
	if !announced.Entries[3].Hidden {
		t.Fatal("the app was not told about the hidden entry")
	}
}
