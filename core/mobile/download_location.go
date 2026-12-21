package mobile

import (
	"context"
	"errors"
	"fmt"
	"os"

	"github.com/letsmoe/drift/core/download"
)

var errNoDescriptor = errors.New("the platform returned no file descriptor")

// DownloadVolume is the shared music folder, which the platform manages
// because it is not reachable by path (Android's MediaStore, from Android 10).
// Implemented in Kotlin. Files are named by locations that only the platform
// understands, and the core stores them.
type DownloadVolume interface {
	// Create adds an empty file that other apps cannot see yet and returns its
	// location. relativePath uses slashes and lies below the Drift folder, for
	// example "Sub Focus/Portals/Ray Of Sun.opus". It never takes a name that is
	// in use: the platform picks another.
	Create(relativePath, mimeType string) (string, error)
	// OpenFile opens a file and hands over a file descriptor that the core owns
	// and closes: for reading, or for writing from the start.
	OpenFile(location string, write bool) (int64, error)
	// Publish makes a created file, now complete, visible to other apps.
	Publish(location string) error
	// Remove deletes a file. One that is already gone is not an error.
	Remove(location string) error
}

// volumeAdapter lets the manager use a platform volume.
type volumeAdapter struct {
	volume DownloadVolume
}

func (adapter volumeAdapter) Create(relativePath, mimeType string) (string, error) {
	location, err := adapter.volume.Create(relativePath, mimeType)
	if err != nil {
		return "", fmt.Errorf("create %s: %w", relativePath, err)
	}
	return location, nil
}

func (adapter volumeAdapter) OpenFile(location string, write bool) (*os.File, error) {
	descriptor, err := adapter.volume.OpenFile(location, write)
	if err != nil {
		return nil, fmt.Errorf("open %s: %w", location, err)
	}
	if descriptor < 0 {
		return nil, fmt.Errorf("open %s: %w", location, errNoDescriptor)
	}
	return os.NewFile(uintptr(descriptor), location), nil
}

func (adapter volumeAdapter) Publish(location string) error {
	err := adapter.volume.Publish(location)
	if err != nil {
		return fmt.Errorf("publish %s: %w", location, err)
	}
	return nil
}

func (adapter volumeAdapter) Remove(location string) error {
	err := adapter.volume.Remove(location)
	if err != nil {
		return fmt.Errorf("remove %s: %w", location, err)
	}
	return nil
}

// SetDownloadVolume hands in the shared music folder, or nil when the platform
// has none. Call it once after Open: until then a download waits while it is
// meant for the shared folder, and a move that was cut short continues.
func (core *Core) SetDownloadVolume(volume DownloadVolume) {
	if core.downloads == nil {
		return
	}
	if volume == nil {
		core.downloads.SetPublicVolume(nil)
		return
	}
	core.downloads.SetPublicVolume(volumeAdapter{volume: volume})
}

// DownloadLocation returns the download.LocationStatus JSON: where downloads
// are kept ("private" or "public"), whether the shared folder is available and
// how many finished downloads are still being moved.
func (core *Core) DownloadLocation() (string, error) {
	manager, err := core.requireDownloads()
	if err != nil {
		return "", err
	}
	status, err := manager.Location(core.ctx)
	return encodeResult(status, err)
}

// SetDownloadLocation chooses where downloads are kept, "private" (the app's own
// folder, the default) or "public" (the shared music folder). Finished downloads
// move there in the background.
func (core *Core) SetDownloadLocation(place string) error {
	return core.withDownloads(func(ctx context.Context, manager *download.Manager) error {
		return manager.SetLocation(ctx, download.Place(place))
	})
}
