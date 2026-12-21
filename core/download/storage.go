package download

import (
	"context"
	"errors"
	"io"

	"github.com/letsmoe/drift/core/music"
)

// Place says where a finished download's audio is kept.
type Place string

// Places. Everything but the audio (partial files, covers) stays private.
const (
	// PlacePrivate is the app's own downloads directory, which no other app can reach.
	PlacePrivate Place = "private"
	// PlacePublic is a shared music folder the platform manages, with readable, tagged files.
	PlacePublic Place = "public"
)

// ErrPublicUnavailable is returned when the public place is chosen on a
// platform that gave the manager no shared folder.
var ErrPublicUnavailable = errors.New("download: no shared music folder on this platform")

// Storage keeps the audio of finished downloads. A file is named by an opaque
// location that the storage hands out and the manager remembers.
type Storage interface {
	// Put keeps the complete audio file of a song and returns where. It reads
	// song.SourcePath and leaves it alone, except that the private storage
	// takes it in place when the file is not there yet. A failed Put leaves
	// nothing behind.
	Put(ctx context.Context, song Song) (Stored, error)
	// Open starts a read of the file at location from its beginning.
	Open(location string) (io.ReadSeekCloser, error)
	// Size is the length of the file at location; it fails when the file is gone.
	Size(location string) (int64, error)
	// Remove deletes the file at location. A file that is gone is not an error.
	Remove(location string) error
}

// Song is a finished download offered to a Storage.
type Song struct {
	Track music.Track
	// SourcePath is the complete audio file in the private downloads directory.
	SourcePath string
	// MimeType is the container of the source, for example audio/webm.
	MimeType string
	// CoverPath is the downloaded cover image, or empty without one.
	CoverPath string
}

// Stored is what a Storage kept.
type Stored struct {
	// Location names the file inside the storage.
	Location string
	// MimeType is the container as stored, which differs from the song's when it was remuxed.
	MimeType  string
	SizeBytes int64
}
