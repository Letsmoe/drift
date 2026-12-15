package mobile

import (
	"context"
	"fmt"
	"strings"
	"testing"

	"github.com/letsmoe/drift/core/music"
	"github.com/letsmoe/drift/core/queue"
	"github.com/letsmoe/drift/core/recommend"
)

// holeCatalog serves a line of artists a0, a1, ..., where every artist relates
// to the next one and, for a1, also to a side artist "side".
type holeCatalog struct {
	length int
}

func (catalog holeCatalog) Radio(context.Context, string) ([]music.Track, error) {
	return nil, nil
}

func (catalog holeCatalog) SearchSongs(context.Context, string) ([]music.Track, error) {
	return nil, nil
}

func (catalog holeCatalog) Album(context.Context, string) (music.AlbumPage, error) {
	return music.AlbumPage{}, nil
}

func (catalog holeCatalog) Home(context.Context) (music.HomePage, error) {
	return music.HomePage{}, nil
}

func (catalog holeCatalog) Artist(_ context.Context, browseID string) (music.ArtistPage, error) {
	songs := []music.Track{}
	for _, suffix := range []string{"1", "2", "3"} {
		songs = append(songs, music.Track{
			VideoID: browseID + "-" + suffix, Title: "Song " + suffix,
			Artists: []music.Artist{{ID: browseID, Name: browseID}},
		})
	}
	page := music.ArtistPage{ID: browseID, Name: browseID, TopSongs: songs}
	related := catalog.relatedOf(browseID)
	if len(related) > 0 {
		page.Shelves = []music.Shelf{{Title: "Fans might also like", Items: related}}
	}
	return page, nil
}

func (catalog holeCatalog) relatedOf(browseID string) []music.Item {
	var index int
	_, err := fmt.Sscanf(browseID, "a%d", &index)
	if err != nil || index+1 >= catalog.length {
		return nil
	}
	related := []music.Item{{Kind: music.ItemKindArtist, ID: fmt.Sprintf("a%d", index+1), Title: "Next"}}
	if index == 1 {
		related = append(related, music.Item{Kind: music.ItemKindArtist, ID: "side", Title: "Side"})
	}
	return related
}

func openHoleCore(t *testing.T, length int) *Core {
	t.Helper()
	core, _ := openTestCore(t)
	core.engine = recommend.New(core.library, holeCatalog{length: length})
	return core
}

func TestHoleStartExtendAndChooseBranch(t *testing.T) {
	core := openHoleCore(t, 12)

	started, err := core.HoleStart("a0")
	if err != nil {
		t.Fatal(err)
	}
	hole := decodeInto[recommend.Hole](t, started)
	if len(hole.Steps) != 5 || hole.Steps[0].Artist.ID != "a0" || hole.Steps[4].Artist.ID != "a4" {
		t.Fatalf("started hole = %+v", hole.Steps)
	}

	extended, err := core.HoleExtend(2)
	if err != nil {
		t.Fatal(err)
	}
	if got := len(decodeInto[recommend.Hole](t, extended).Steps); got != 7 {
		t.Fatalf("extended steps = %d, want 7", got)
	}

	branched, err := core.HoleChoose(2, 1)
	if err != nil {
		t.Fatal(err)
	}
	hole = decodeInto[recommend.Hole](t, branched)
	if hole.Steps[2].Artist.ID != "side" || hole.Steps[2].Chosen != 1 {
		t.Fatalf("branch step = %+v", hole.Steps[2])
	}
	if state := decodeInto[recommend.Hole](t, core.HoleState()); len(state.Steps) != len(hole.Steps) {
		t.Fatalf("state has %d steps, want %d", len(state.Steps), len(hole.Steps))
	}
}

func TestHoleCallsFailWithoutAHole(t *testing.T) {
	core := openHoleCore(t, 3)

	if core.HoleState() != "null" {
		t.Errorf("state before a start = %s, want null", core.HoleState())
	}
	if _, err := core.HoleExtend(1); err == nil {
		t.Error("extending without a hole must fail")
	}
	if _, err := core.HolePlay(0); err == nil {
		t.Error("playing without a hole must fail")
	}
}

func TestHolePlayQueuesTheChainUnderItsContext(t *testing.T) {
	core := openHoleCore(t, 12)
	_, err := core.HoleStart("a0")
	if err != nil {
		t.Fatal(err)
	}

	encoded, err := core.HolePlay(1)
	if err != nil {
		t.Fatal(err)
	}

	state := decodeInto[queue.State](t, encoded)
	if !strings.HasPrefix(state.Context, holeContextPrefix) {
		t.Fatalf("context = %q", state.Context)
	}
	if len(state.Entries) != 12 || state.Entries[0].Track.VideoID != "a1-1" {
		t.Fatalf("queue has %d entries starting with %s, want 12 from a1-1", len(state.Entries), state.Entries[0].Track.VideoID)
	}
}

func TestHolePlayTrackStartsAtTheTappedSong(t *testing.T) {
	core := openHoleCore(t, 12)
	_, err := core.HoleStart("a0")
	if err != nil {
		t.Fatal(err)
	}

	encoded, err := core.HolePlayTrack(1, 2)
	if err != nil {
		t.Fatal(err)
	}

	state := decodeInto[queue.State](t, encoded)
	if len(state.Entries) != 12 {
		t.Fatalf("queue has %d entries, want the 12 of the chain from step 1", len(state.Entries))
	}
	if state.Index != 2 || state.Entries[state.Index].Track.VideoID != "a1-3" {
		t.Fatalf("current = %d (%s), want the third song of step 1", state.Index, state.Entries[state.Index].Track.VideoID)
	}
}

func TestHolePlayTrackClampsTheSongIndex(t *testing.T) {
	core := openHoleCore(t, 12)
	_, _ = core.HoleStart("a0")

	encoded, err := core.HolePlayTrack(1, 99)
	if err != nil {
		t.Fatal(err)
	}

	state := decodeInto[queue.State](t, encoded)
	if state.Entries[state.Index].Track.VideoID != "a1-3" {
		t.Fatalf("started at %s, want the last song of step 1", state.Entries[state.Index].Track.VideoID)
	}
}

func TestAutoplayExtendsTheHoleWhilePlayingIt(t *testing.T) {
	core := openHoleCore(t, 12)
	_, err := core.HoleStart("a0")
	if err != nil {
		t.Fatal(err)
	}
	_, err = core.HolePlay(0)
	if err != nil {
		t.Fatal(err)
	}

	tracks, err := engineExtender{core: core}.Extend(t.Context(), nil, nil)
	if err != nil {
		t.Fatal(err)
	}

	if len(tracks) != 6 || tracks[0].VideoID != "a5-1" || tracks[5].VideoID != "a6-3" {
		t.Fatalf("extension = %+v, want the songs of a5 and a6", tracks)
	}
	if got := len(decodeInto[recommend.Hole](t, core.HoleState()).Steps); got != 7 {
		t.Errorf("hole has %d steps, want 7", got)
	}
}

func TestAutoplayQueuesStepsTheScreenAddedLater(t *testing.T) {
	core := openHoleCore(t, 12)
	_, _ = core.HoleStart("a0")
	_, _ = core.HolePlay(0)
	_, err := core.HoleExtend(2)
	if err != nil {
		t.Fatal(err)
	}

	tracks, err := engineExtender{core: core}.Extend(t.Context(), nil, nil)
	if err != nil {
		t.Fatal(err)
	}

	if len(tracks) != 6 || tracks[0].VideoID != "a5-1" {
		t.Fatalf("extension = %+v, want the two steps the screen added, not new ones", tracks)
	}
	if got := len(decodeInto[recommend.Hole](t, core.HoleState()).Steps); got != 7 {
		t.Errorf("hole has %d steps, want 7", got)
	}
}

func TestAutoplayIgnoresTheHoleOutsideItsContext(t *testing.T) {
	core := openHoleCore(t, 12)
	_, _ = core.HoleStart("a0")
	_, _ = core.HolePlay(0)
	core.queue.Play([]music.Track{{VideoID: "other"}}, music.ItemKindSong, 0, "album:x")

	tracks, err := core.extendHole(t.Context())

	if err != nil || len(tracks) != 0 {
		t.Fatalf("extension = %+v, %v; want nothing", tracks, err)
	}
	if got := len(decodeInto[recommend.Hole](t, core.HoleState()).Steps); got != 5 {
		t.Errorf("hole has %d steps, want it untouched at 5", got)
	}
}
