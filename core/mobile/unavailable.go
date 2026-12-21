package mobile

import (
	"github.com/letsmoe/drift/core/library"
)

// UnavailableListener hears when the set of videos YouTube refuses to play
// changes. Implemented in Kotlin.
type UnavailableListener interface {
	// OnUnavailableChanged receives the whole set as a JSON array of video IDs.
	OnUnavailableChanged(videoIDsJSON string)
}

// watchUnavailable lets the resolver note refused videos in the library and
// keeps the queue and the app in step with them.
func (core *Core) watchUnavailable(lib *library.Library) {
	core.resolver.UseUnavailableMemory(lib)
	lib.OnChange(func(change library.Change) {
		if change.Kind != library.ChangeUnavailable {
			return
		}
		core.emitUnavailable()
		core.queue.ApplyUnavailable()
	})
}

func (core *Core) emitUnavailable() {
	listener := core.unavailableListener.Load()
	if listener == nil {
		return
	}
	(*listener).OnUnavailableChanged(mustEncode(core.unavailableVideoIDs()))
}

// SetUnavailableListener registers the receiver of changes to the unavailable
// set; nil unregisters it.
func (core *Core) SetUnavailableListener(listener UnavailableListener) {
	if listener == nil {
		core.unavailableListener.Store(nil)
		return
	}
	core.unavailableListener.Store(&listener)
}

// UnavailableVideoIDs returns the video IDs YouTube refused to play for this
// viewer (a region lock, a removal) as a JSON array, remembered for a week or
// until one plays again.
func (core *Core) UnavailableVideoIDs() string {
	return mustEncode(core.unavailableVideoIDs())
}

// IsTrackUnavailable reports whether videoID is remembered as unavailable. The
// player asks after an error to tell a region lock from a failed connection;
// the proxy notes the refusal before it answers, so the answer is ready.
func (core *Core) IsTrackUnavailable(videoID string) bool {
	return core.isUnavailable(videoID)
}

func (core *Core) unavailableVideoIDs() []string {
	if core.library == nil {
		return []string{}
	}
	videoIDs, err := core.library.UnavailableVideoIDs()
	if err != nil {
		core.logger.Warn("unavailable videos", "error", err)
		return []string{}
	}
	return videoIDs
}

// isUnavailable is the queue's test for entries it must step over. The queue
// exists before the library opens, so a missing library marks nothing.
func (core *Core) isUnavailable(videoID string) bool {
	if core.library == nil {
		return false
	}
	return core.library.IsUnavailable(videoID)
}
