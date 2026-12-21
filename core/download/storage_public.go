package download

import (
	"context"
	"fmt"
	"io"
	"log/slog"
	"os"
)

// Volume is a shared music folder that the platform manages, such as Android's
// MediaStore. Files are made and found through it, never by path, and a
// location is whatever string the platform uses to name one.
type Volume interface {
	// Create adds an empty file that other apps cannot see yet. relativePath uses
	// slashes and starts below the folder (Artist/Album/Title.opus). The name is
	// never taken from an existing file: when it is in use the platform picks
	// another.
	Create(relativePath, mimeType string) (location string, err error)
	// OpenFile opens a file for reading, or for writing from the start.
	OpenFile(location string, write bool) (*os.File, error)
	// Publish makes a created file, now complete, visible to other apps.
	Publish(location string) error
	// Remove deletes a file, created or published. One that is gone is not an error.
	Remove(location string) error
}

// publicStorage keeps tagged, readable files in a Volume.
type publicStorage struct {
	volume Volume
	logger *slog.Logger
}

func newPublicStorage(volume Volume, logger *slog.Logger) *publicStorage {
	return &publicStorage{volume: volume, logger: logger}
}

func (storage *publicStorage) Put(_ context.Context, song Song) (Stored, error) {
	prepared := storage.prepare(song)
	defer prepared.discard()

	location, err := storage.volume.Create(publicRelativePath(song.Track, prepared.extension), prepared.mimeType)
	if err != nil {
		return Stored{}, fmt.Errorf("download: create shared file: %w", err)
	}
	size, err := storage.fill(location, prepared.path)
	if err != nil {
		_ = storage.volume.Remove(location)
		return Stored{}, err
	}
	err = storage.volume.Publish(location)
	if err != nil {
		_ = storage.volume.Remove(location)
		return Stored{}, fmt.Errorf("download: publish shared file: %w", err)
	}
	return Stored{Location: location, MimeType: prepared.mimeType, SizeBytes: size}, nil
}

// preparedFile is the file to copy into the volume and what it will be called.
type preparedFile struct {
	path      string
	mimeType  string
	extension string
	// temporary is true when path is a tagged copy that discard deletes.
	temporary bool
}

func (file preparedFile) discard() {
	if file.temporary {
		_ = os.Remove(file.path)
	}
}

// prepare tags the song. When that is not possible the audio goes in as it is:
// a missing tag is better than a missing download.
func (storage *publicStorage) prepare(song Song) preparedFile {
	tagged, err := tagSong(song, tagsOf(song.Track, song.CoverPath))
	if err == nil {
		return preparedFile{path: tagged.path, mimeType: tagged.mimeType, extension: tagged.extension, temporary: true}
	}
	if mediaType(song.MimeType) != "audio/ogg" {
		// An Ogg file here was remuxed and tagged before; it moves between places as it is.
		storage.logger.Warn("download: kept without tags", "videoId", song.Track.VideoID, "error", err)
	}
	return preparedFile{path: song.SourcePath, mimeType: song.MimeType, extension: audioExtension(song.MimeType)}
}

// fill copies the file at path into the volume's file and returns its size.
func (storage *publicStorage) fill(location, path string) (int64, error) {
	source, err := os.Open(path)
	if err != nil {
		return 0, fmt.Errorf("download: open %s: %w", path, err)
	}
	defer func() { _ = source.Close() }()
	destination, err := storage.volume.OpenFile(location, true)
	if err != nil {
		return 0, fmt.Errorf("download: open shared file: %w", err)
	}
	written, copyErr := io.Copy(destination, source)
	closeErr := destination.Close()
	if copyErr != nil || closeErr != nil {
		return 0, fmt.Errorf("download: write shared file: %w", errorsFirst(copyErr, closeErr))
	}
	return written, nil
}

func (storage *publicStorage) Open(location string) (io.ReadSeekCloser, error) {
	file, err := storage.volume.OpenFile(location, false)
	if err != nil {
		return nil, fmt.Errorf("download: open shared file: %w", err)
	}
	return file, nil
}

func (storage *publicStorage) Size(location string) (int64, error) {
	file, err := storage.volume.OpenFile(location, false)
	if err != nil {
		return 0, fmt.Errorf("download: open shared file: %w", err)
	}
	defer func() { _ = file.Close() }()
	info, err := file.Stat()
	if err != nil {
		return 0, fmt.Errorf("download: stat shared file: %w", err)
	}
	return info.Size(), nil
}

func (storage *publicStorage) Remove(location string) error {
	err := storage.volume.Remove(location)
	if err != nil {
		return fmt.Errorf("download: remove shared file: %w", err)
	}
	return nil
}
