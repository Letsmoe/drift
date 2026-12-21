package download

import (
	"context"
	"errors"
	"fmt"
	"io"
	"io/fs"
	"os"
	"path/filepath"
)

// privateStorage keeps audio as plain files named after the video ID in the
// downloads directory; a location is the file's path.
type privateStorage struct {
	directory string
}

func (storage privateStorage) Put(_ context.Context, song Song) (Stored, error) {
	target := filepath.Join(storage.directory, song.Track.VideoID+audioExtension(song.MimeType))
	if song.SourcePath != target {
		err := os.Rename(song.SourcePath, target)
		if err != nil {
			return Stored{}, fmt.Errorf("download: keep %s: %w", song.Track.VideoID, err)
		}
	}
	size, err := storage.Size(target)
	if err != nil {
		return Stored{}, err
	}
	return Stored{Location: target, MimeType: song.MimeType, SizeBytes: size}, nil
}

func (storage privateStorage) Open(location string) (io.ReadSeekCloser, error) {
	file, err := os.Open(location)
	if err != nil {
		return nil, fmt.Errorf("download: open %s: %w", location, err)
	}
	return file, nil
}

func (storage privateStorage) Size(location string) (int64, error) {
	info, err := os.Stat(location)
	if err != nil {
		return 0, fmt.Errorf("download: stat %s: %w", location, err)
	}
	return info.Size(), nil
}

func (storage privateStorage) Remove(location string) error {
	err := os.Remove(location)
	if err != nil && !errors.Is(err, fs.ErrNotExist) {
		return fmt.Errorf("download: remove %s: %w", location, err)
	}
	return nil
}
