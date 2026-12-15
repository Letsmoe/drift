package mobile

import (
	"errors"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/releases"
)

var errReleasesUnavailable = errors.New("new releases need the local library, which could not be opened")

// ReleaseListener receives the releases a background refresh found. Implemented in Kotlin.
type ReleaseListener interface {
	// OnNewReleases receives the library.Release JSON array of releases Drift
	// saw for the first time, after the refresh at startup or the one every 12 hours.
	OnNewReleases(releasesJSON string)
}

// startReleases refreshes the new releases feed in the background: shortly
// after startup and every 12 hours while the core lives.
func (core *Core) startReleases() {
	if core.library == nil {
		return
	}
	service := releases.New(core.library, core.innertube, core.engine, releases.WithLogger(core.logger))
	core.releases = service
	go service.Run(core.ctx, core.emitNewReleases)
}

func (core *Core) emitNewReleases(added []library.Release) {
	listener := core.releaseListener.Load()
	if listener == nil {
		return
	}
	(*listener).OnNewReleases(mustEncode(added))
}

// SetReleaseListener registers the receiver of newly found releases; nil unregisters it.
func (core *Core) SetReleaseListener(listener ReleaseListener) {
	if listener == nil {
		core.releaseListener.Store(nil)
		return
	}
	core.releaseListener.Store(&listener)
}

// Releases lists the new releases as library.Release JSON, newest first:
// albums and singles of followed and strongly liked artists that Drift first
// saw in the last 60 days. "seen" tells whether the user looked at one.
func (core *Core) Releases() (string, error) {
	if core.releases == nil {
		return "", errReleasesUnavailable
	}
	listed, err := core.releases.List(core.ctx)
	return encodeResult(listed, err)
}

// UnseenReleaseCount counts the new releases the user has not looked at.
func (core *Core) UnseenReleaseCount() (int, error) {
	if core.releases == nil {
		return 0, errReleasesUnavailable
	}
	return core.releases.UnseenCount(core.ctx)
}

// RefreshReleases reads the artists' pages now and returns the releases found
// for the first time as library.Release JSON. It fails when no artist page
// could be read, which usually means being offline.
func (core *Core) RefreshReleases() (string, error) {
	if core.releases == nil {
		return "", errReleasesUnavailable
	}
	added, err := core.releases.Refresh(core.ctx)
	return encodeResult(added, err)
}

// MarkReleasesSeen marks releases as looked at; idsJSON is a JSON array of release IDs.
func (core *Core) MarkReleasesSeen(idsJSON string) error {
	if core.releases == nil {
		return errReleasesUnavailable
	}
	var ids []string
	err := decode(idsJSON, &ids)
	if err != nil {
		return err
	}
	return core.releases.MarkSeen(core.ctx, ids)
}

// MarkAllReleasesSeen marks every release as looked at.
func (core *Core) MarkAllReleasesSeen() error {
	if core.releases == nil {
		return errReleasesUnavailable
	}
	return core.releases.MarkAllSeen(core.ctx)
}

// TakeReleaseAnnouncements returns, as library.Release JSON, the unseen new
// releases no notification has announced yet, and marks them announced. Call
// it for a notification: each release is returned once.
func (core *Core) TakeReleaseAnnouncements() (string, error) {
	if core.releases == nil {
		return "", errReleasesUnavailable
	}
	announced, err := core.releases.TakeAnnouncements(core.ctx)
	return encodeResult(announced, err)
}
