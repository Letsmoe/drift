package mobile

import (
	"encoding/json"
	"sync"
	"testing"

	"github.com/letsmoe/drift/core/queue"
)

type recordingUnavailableListener struct {
	mutex sync.Mutex
	sets  []string
}

func (listener *recordingUnavailableListener) OnUnavailableChanged(videoIDsJSON string) {
	listener.mutex.Lock()
	defer listener.mutex.Unlock()
	listener.sets = append(listener.sets, videoIDsJSON)
}

func (listener *recordingUnavailableListener) lastSet() string {
	listener.mutex.Lock()
	defer listener.mutex.Unlock()
	if len(listener.sets) == 0 {
		return ""
	}
	return listener.sets[len(listener.sets)-1]
}

func TestUnavailableVideosAreListedAndAnnounced(t *testing.T) {
	core, _ := openTestCore(t)
	listener := &recordingUnavailableListener{}
	core.SetUnavailableListener(listener)

	if core.IsTrackUnavailable("b") {
		t.Fatal("a fresh library knows an unavailable song")
	}
	err := core.library.RememberUnavailable(core.ctx, "b", "This video is not available")
	if err != nil {
		t.Fatal(err)
	}

	if !core.IsTrackUnavailable("b") {
		t.Fatal("the refused song is not reported unavailable")
	}
	var listed []string
	err = json.Unmarshal([]byte(core.UnavailableVideoIDs()), &listed)
	if err != nil || len(listed) != 1 || listed[0] != "b" {
		t.Fatalf("UnavailableVideoIDs = %v, %v", listed, err)
	}
	if listener.lastSet() != `["b"]` {
		t.Fatalf("the app heard %q, want the whole set", listener.lastSet())
	}

	err = core.library.ForgetUnavailable(core.ctx, "b")
	if err != nil {
		t.Fatal(err)
	}
	if listener.lastSet() != `[]` {
		t.Fatalf("the app heard %q after the song played again, want an empty set", listener.lastSet())
	}
}

func TestUnavailableSongsAreSkippedByTheQueueAndMarkedAtOnce(t *testing.T) {
	core, listener := openTestCore(t)
	state, err := core.QueuePlay(hiddenTracksJSON, "song", 0, "album:x")
	if err != nil {
		t.Fatal(err)
	}
	if len(decodeInto[queue.State](t, state).Entries) != 4 {
		t.Fatal("the queue did not take the tracks")
	}

	for _, videoID := range []string{"b", "c"} {
		err = core.library.RememberUnavailable(core.ctx, videoID, "This video is not available")
		if err != nil {
			t.Fatal(err)
		}
	}

	announced := decodeInto[queue.State](t, listener.lastState())
	if !announced.Entries[1].Unavailable || !announced.Entries[2].Unavailable || announced.Entries[3].Unavailable {
		t.Fatal("the app was not told which entries cannot play")
	}
	step := decodeInto[queueStep](t, core.QueueNext())
	if !step.Moved || step.State.Index != 3 {
		t.Fatalf("Next landed on %d, want the first song that can play (3)", step.State.Index)
	}
}
