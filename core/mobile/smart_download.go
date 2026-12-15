package mobile

import (
	"context"

	"github.com/letsmoe/drift/core/download"
)

// SetSmartDownloads turns smart downloads on or off. On, the most played songs and
// the newest likes are downloaded within the storage limit and kept up to date; off,
// the files nothing else needs are deleted.
func (core *Core) SetSmartDownloads(enabled bool) error {
	return core.withDownloads(func(ctx context.Context, manager *download.Manager) error {
		return manager.SetSmartEnabled(ctx, enabled)
	})
}

// SetSmartDownloadLimit sets the storage limit of smart downloads in megabytes
// (at least 100). The set is fitted to it right away when smart downloads are on.
func (core *Core) SetSmartDownloadLimit(megabytes int) error {
	return core.withDownloads(func(ctx context.Context, manager *download.Manager) error {
		return manager.SetSmartLimit(ctx, megabytes)
	})
}

// SmartDownloadStatus returns the download.SmartStatus JSON: whether smart downloads
// are on, their limit, the bytes the finished downloads take and the track counts.
func (core *Core) SmartDownloadStatus() (string, error) {
	manager, err := core.requireDownloads()
	if err != nil {
		return "", err
	}
	status, err := manager.SmartStatus(core.ctx)
	return encodeResult(status, err)
}

// SmartDownloadVideoIDs returns the video IDs of the smart set as a JSON array,
// highest priority first, so the app can mark those tracks.
func (core *Core) SmartDownloadVideoIDs() (string, error) {
	manager, err := core.requireDownloads()
	if err != nil {
		return "", err
	}
	videoIDs, err := manager.SmartVideoIDs(core.ctx)
	return encodeResult(videoIDs, err)
}
