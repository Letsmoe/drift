package mobile

import (
	"encoding/json"
	"regexp"
	"sync"
	"testing"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
	"github.com/letsmoe/drift/core/queue"
)

type recordingListener struct {
	mutex  sync.Mutex
	states []string
}

func (listener *recordingListener) OnQueueChanged(stateJSON string) {
	listener.mutex.Lock()
	defer listener.mutex.Unlock()
	listener.states = append(listener.states, stateJSON)
}

func (listener *recordingListener) lastState() string {
	listener.mutex.Lock()
	defer listener.mutex.Unlock()
	if len(listener.states) == 0 {
		return ""
	}
	return listener.states[len(listener.states)-1]
}

const twoTracksJSON = `[
	{"videoId":"vid1","title":"One","artists":[{"name":"A","id":"a1"}]},
	{"videoId":"vid2","title":"Two"}
]`

func openTestCore(t *testing.T) (*Core, *recordingListener) {
	t.Helper()
	listener := &recordingListener{}
	core, err := Open(t.TempDir(), listener)
	if err != nil {
		t.Fatalf("Open: %v", err)
	}
	t.Cleanup(core.Close)
	return core, listener
}

func decodeInto[T any](t *testing.T, encoded string) T {
	t.Helper()
	var value T
	err := json.Unmarshal([]byte(encoded), &value)
	if err != nil {
		t.Fatalf("decode %q: %v", encoded, err)
	}
	return value
}

func TestStreamURL(t *testing.T) {
	core, _ := openTestCore(t)
	pattern := regexp.MustCompile(`^http://127\.0\.0\.1:\d+/stream/abc$`)
	url := core.StreamURL("abc")
	if !pattern.MatchString(url) {
		t.Fatalf("StreamURL = %q", url)
	}
}

func TestEmptyListsEncodeAsArrays(t *testing.T) {
	core, _ := openTestCore(t)
	liked, err := core.LikedTracks()
	if err != nil {
		t.Fatal(err)
	}
	if liked != "[]" {
		t.Fatalf("LikedTracks = %s", liked)
	}
	searches, err := core.RecentSearches(5)
	if err != nil {
		t.Fatal(err)
	}
	if searches != "[]" {
		t.Fatalf("RecentSearches = %s", searches)
	}
}

// Lyrics answers "null" for a track without lyrics through encodeResult(nil, nil).
func TestNilEncodesAsNull(t *testing.T) {
	encoded, err := encodeResult(nil, nil)
	if err != nil || encoded != "null" {
		t.Fatalf("encodeResult(nil) = %q, %v", encoded, err)
	}
}

func TestNestedNilSlicesEncodeAsArrays(t *testing.T) {
	encoded := mustEncode(queue.State{})
	if encoded != `{"entries":[],"index":0,"shuffle":false,"magicShuffle":false,"repeat":"","autoplay":false,"context":""}` {
		t.Fatalf("state = %s", encoded)
	}
}

func TestPlaylistRoundTrip(t *testing.T) {
	core, _ := openTestCore(t)
	created, err := core.CreatePlaylist("Mix")
	if err != nil {
		t.Fatal(err)
	}
	playlist := decodeInto[library.Playlist](t, created)
	err = core.AddToPlaylist(playlist.ID, twoTracksJSON)
	if err != nil {
		t.Fatal(err)
	}
	loaded, err := core.LibraryPlaylist(playlist.ID)
	if err != nil {
		t.Fatal(err)
	}
	if got := len(decodeInto[library.Playlist](t, loaded).Entries); got != 2 {
		t.Fatalf("playlist has %d entries, want 2", got)
	}
	summaries, err := core.Playlists()
	if err != nil {
		t.Fatal(err)
	}
	if got := len(decodeInto[[]library.PlaylistSummary](t, summaries)); got != 1 {
		t.Fatalf("%d playlists, want 1", got)
	}
}

func TestInsertIntoPlaylistKeepsThePosition(t *testing.T) {
	core, _ := openTestCore(t)
	created, err := core.CreatePlaylist("Mix")
	if err != nil {
		t.Fatal(err)
	}
	playlist := decodeInto[library.Playlist](t, created)
	err = core.AddToPlaylist(playlist.ID, twoTracksJSON)
	if err != nil {
		t.Fatal(err)
	}
	err = core.InsertIntoPlaylist(playlist.ID, `[{"videoId":"vid3","title":"Three"}]`, 1)
	if err != nil {
		t.Fatal(err)
	}
	loaded, err := core.LibraryPlaylist(playlist.ID)
	if err != nil {
		t.Fatal(err)
	}
	entries := decodeInto[library.Playlist](t, loaded).Entries
	if len(entries) != 3 || entries[1].Track.VideoID != "vid3" {
		t.Fatalf("entries = %s", loaded)
	}
}

func TestLikeRoundTrip(t *testing.T) {
	core, _ := openTestCore(t)
	err := core.SetRating(`{"videoId":"vid1","title":"One"}`, "song", 1)
	if err != nil {
		t.Fatal(err)
	}
	liked, err := core.LikedTracks()
	if err != nil {
		t.Fatal(err)
	}
	tracks := decodeInto[[]map[string]any](t, liked)
	if len(tracks) != 1 || tracks[0]["videoId"] != "vid1" {
		t.Fatalf("liked = %s", liked)
	}
	ratings, err := core.Ratings(`["vid1","other"]`)
	if err != nil {
		t.Fatal(err)
	}
	if got := decodeInto[map[string]int](t, ratings); got["vid1"] != 1 || len(got) != 1 {
		t.Fatalf("ratings = %s", ratings)
	}
}

func TestHistoryPages(t *testing.T) {
	core, _ := openTestCore(t)
	empty, err := core.History("", 0)
	if err != nil {
		t.Fatal(err)
	}
	if empty != `{"entries":[],"cursor":""}` {
		t.Fatalf("empty history = %s", empty)
	}
	for _, videoID := range []string{"vid1", "vid2", "vid2", "vid3"} {
		playID, err := core.StartPlay(`{"videoId":"`+videoID+`","title":"T"}`, "song", "queue")
		if err != nil {
			t.Fatal(err)
		}
		err = core.UpdatePlay(playID, 42, true)
		if err != nil {
			t.Fatal(err)
		}
	}

	type historyPage struct {
		Entries []struct {
			Track           struct{ VideoID string }
			ProgressSeconds int
			Completed       bool
			PlayCount       int
		}
		Cursor string
	}
	encoded, err := core.History("", 2)
	if err != nil {
		t.Fatal(err)
	}
	first := decodeInto[historyPage](t, encoded)
	if len(first.Entries) != 2 || first.Entries[0].Track.VideoID != "vid3" || first.Entries[1].PlayCount != 2 {
		t.Fatalf("first page = %s", encoded)
	}
	if first.Entries[1].ProgressSeconds != 42 || !first.Entries[1].Completed || first.Cursor == "" {
		t.Fatalf("first page = %s", encoded)
	}
	encoded, err = core.History(first.Cursor, 2)
	if err != nil {
		t.Fatal(err)
	}
	second := decodeInto[historyPage](t, encoded)
	if len(second.Entries) != 1 || second.Entries[0].Track.VideoID != "vid1" || second.Cursor != "" {
		t.Fatalf("second page = %s", encoded)
	}
}

func TestSavedItems(t *testing.T) {
	core, _ := openTestCore(t)
	err := core.Save(`{"kind":"album","id":"MPREb_1","title":"Album"}`)
	if err != nil {
		t.Fatal(err)
	}
	saved, err := core.IsSaved("album", "MPREb_1")
	if err != nil || !saved {
		t.Fatalf("IsSaved = %v, %v", saved, err)
	}
	items, err := core.SavedItems()
	if err != nil {
		t.Fatal(err)
	}
	if got := len(decodeInto[[]library.SavedItem](t, items)); got != 1 {
		t.Fatalf("%d saved items, want 1", got)
	}
	err = core.Unsave("album", "MPREb_1")
	if err != nil {
		t.Fatal(err)
	}
	items, err = core.SavedItems()
	if err != nil || items != "[]" {
		t.Fatalf("SavedItems after unsave = %s, %v", items, err)
	}
}

func TestQueuePlayAndStep(t *testing.T) {
	core, listener := openTestCore(t)
	played, err := core.QueuePlay(twoTracksJSON, "song", 0, "test")
	if err != nil {
		t.Fatal(err)
	}
	state := decodeInto[queue.State](t, played)
	if len(state.Entries) != 2 || state.Index != 0 || state.Context != "test" {
		t.Fatalf("state = %s", played)
	}
	if listener.lastState() != played {
		t.Fatalf("listener got %q, want %q", listener.lastState(), played)
	}

	step := decodeInto[struct {
		State queue.State `json:"state"`
		Moved bool        `json:"moved"`
	}](t, core.QueueNext())
	if !step.Moved || step.State.Index != 1 {
		t.Fatalf("next step = %+v", step)
	}
	if core.QueueState() == "" {
		t.Fatal("empty QueueState")
	}
}

func TestQueueInsertPutsARemovedEntryBack(t *testing.T) {
	core, _ := openTestCore(t)
	played, err := core.QueuePlay(twoTracksJSON, "song", 0, "test")
	if err != nil {
		t.Fatal(err)
	}
	state := decodeInto[queue.State](t, played)
	removed := state.Entries[1]
	state = decodeInto[queue.State](t, core.QueueRemove(removed.ID))
	if len(state.Entries) != 1 {
		t.Fatalf("after remove: %+v", state.Entries)
	}

	trackJSON, err := json.Marshal([]music.Track{removed.Track})
	if err != nil {
		t.Fatal(err)
	}
	restored, err := core.QueueInsert(string(trackJSON), 1)
	if err != nil {
		t.Fatal(err)
	}
	state = decodeInto[queue.State](t, restored)
	if len(state.Entries) != 2 || state.Entries[1].Track.VideoID != removed.Track.VideoID {
		t.Fatalf("after insert: %s", restored)
	}
}

func TestInvalidJSONIsAnError(t *testing.T) {
	core, _ := openTestCore(t)
	_, err := core.QueueAdd("not json")
	if err == nil {
		t.Fatal("expected error")
	}
}
