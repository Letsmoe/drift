package mobile

import (
	"encoding/json"

	"github.com/letsmoe/drift/core/jam"
	"github.com/letsmoe/drift/core/music"
	"github.com/letsmoe/drift/core/queue"
)

const (
	queueSnapshotSetting = "queue.snapshot"
	queuePositionSetting = "queue.position"
)

// queuePosition is where the current entry was when playback last reported.
type queuePosition struct {
	EntryID int64 `json:"entryId"`
	Seconds int   `json:"seconds"`
}

// restoredQueue is the result of RestoreQueue. Restored is false when the queue
// stayed as it was: it already held entries, or there was nothing saved.
type restoredQueue struct {
	State           queue.State `json:"state"`
	Restored        bool        `json:"restored"`
	PositionSeconds int         `json:"positionSeconds"`
}

// saveQueueSnapshot keeps the queue in the library so the next start can bring
// it back. A guest in a jam shows the host's queue, which is not worth keeping.
func (core *Core) saveQueueSnapshot(state queue.State) {
	if core.library == nil || core.isJamGuest() {
		return
	}
	encoded, err := encode(state)
	if err != nil {
		core.logger.Warn("encode queue snapshot", "error", err)
		return
	}
	err = core.library.SetSetting(core.ctx, queueSnapshotSetting, encoded)
	if err != nil {
		core.logger.Warn("save queue snapshot", "error", err)
	}
}

func (core *Core) isJamGuest() bool {
	session := core.currentJam()
	if session == nil {
		return false
	}
	return session.State().Role == jam.RoleGuest
}

// SaveQueuePosition remembers how far into the entry the player is, in seconds.
func (core *Core) SaveQueuePosition(entryID int64, seconds int) error {
	lib, err := core.requireLibrary()
	if err != nil {
		return err
	}
	encoded, err := encode(queuePosition{EntryID: entryID, Seconds: seconds})
	if err != nil {
		return err
	}
	return lib.SetSetting(core.ctx, queuePositionSetting, encoded)
}

// RestoreQueue brings back the queue saved by the last run when the queue is
// still empty. It returns {"state", "restored", "positionSeconds"} JSON; the
// position is only given for the saved queue's current entry.
func (core *Core) RestoreQueue() (string, error) {
	lib, err := core.requireLibrary()
	if err != nil {
		return "", err
	}
	current := core.queue.State()
	if len(current.Entries) > 0 {
		return encode(restoredQueue{State: current})
	}
	snapshot, found, err := lib.Setting(core.ctx, queueSnapshotSetting)
	if err != nil || !found {
		return encode(restoredQueue{State: current})
	}
	var saved queue.State
	err = json.Unmarshal([]byte(snapshot), &saved)
	if err != nil {
		core.logger.Warn("read queue snapshot", "error", err)
		return encode(restoredQueue{State: current})
	}
	if len(saved.Entries) == 0 {
		return encode(restoredQueue{State: current})
	}
	core.refreshLocalCovers(&saved)
	adopted := core.queue.Adopt(saved)
	return encode(restoredQueue{State: adopted, Restored: true, PositionSeconds: core.savedPositionFor(adopted)})
}

// refreshLocalCovers repoints the covers a saved queue holds at this run's
// stream proxy: the snapshot has the port of the run that saved it, which is
// gone. A track without a downloaded cover gets its remote thumbnails back.
func (core *Core) refreshLocalCovers(state *queue.State) {
	for index := range state.Entries {
		track := &state.Entries[index].Track
		if len(music.WithoutLocalCovers(track.Thumbnails)) == len(track.Thumbnails) {
			continue
		}
		if core.hasDownloadedCover(track.VideoID) {
			track.Thumbnails = []music.Thumbnail{{URL: core.coverURL(track.VideoID)}}
			continue
		}
		*track = track.WithoutLocalCover()
	}
}

func (core *Core) hasDownloadedCover(videoID string) bool {
	if core.downloads == nil {
		return false
	}
	_, found := core.downloads.CoverFile(videoID)
	return found
}

func (core *Core) savedPositionFor(state queue.State) int {
	if state.Index < 0 || state.Index >= len(state.Entries) {
		return 0
	}
	encoded, found, err := core.library.Setting(core.ctx, queuePositionSetting)
	if err != nil || !found {
		return 0
	}
	var saved queuePosition
	err = json.Unmarshal([]byte(encoded), &saved)
	if err != nil {
		return 0
	}
	if saved.EntryID != state.Entries[state.Index].ID {
		return 0
	}
	return max(saved.Seconds, 0)
}
