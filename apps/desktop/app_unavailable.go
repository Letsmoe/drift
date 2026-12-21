package main

import (
	"github.com/letsmoe/drift/core/library"
)

// unavailableEvent carries the video IDs YouTube refuses to play here, as a
// list, whenever that set changes.
const unavailableEvent = "unavailable"

// watchUnavailable keeps the queue and the frontend in step with the videos the
// resolver finds unavailable.
func (app *App) watchUnavailable(lib *library.Library) {
	app.resolver.UseUnavailableMemory(lib)
	lib.OnChange(func(change library.Change) {
		if change.Kind != library.ChangeUnavailable {
			return
		}
		app.emit(unavailableEvent, app.UnavailableVideoIDs())
		app.queue.ApplyUnavailable()
	})
}

// isUnavailable is the queue's test for entries it should step over. The queue
// exists before the library opens, so a missing library hides nothing.
func (app *App) isUnavailable(videoID string) bool {
	if app.library == nil {
		return false
	}
	return app.library.IsUnavailable(videoID)
}

// UnavailableVideoIDs lists the videos YouTube refused to play for this viewer
// (a region lock, a removal), remembered for a week or until one plays again.
func (app *App) UnavailableVideoIDs() []string {
	if app.library == nil {
		return []string{}
	}
	videoIDs, err := app.library.UnavailableVideoIDs()
	if err != nil {
		app.logger.Warn("unavailable videos", "error", err)
		return []string{}
	}
	return videoIDs
}

// IsTrackUnavailable reports whether videoID is remembered as unavailable. The
// player asks after an audio error to tell a region lock from a failed
// connection.
func (app *App) IsTrackUnavailable(videoID string) bool {
	return app.isUnavailable(videoID)
}
