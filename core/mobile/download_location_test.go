package mobile

import (
	"errors"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"syscall"
	"testing"

	"github.com/letsmoe/drift/core/download"
)

// directoryVolume is a DownloadVolume over a directory that hands out file
// descriptors, the way the Kotlin side does.
type directoryVolume struct {
	directory string
	removed   []string
}

func (volume *directoryVolume) Create(relativePath, _ string) (string, error) {
	location := filepath.Join(volume.directory, filepath.FromSlash(relativePath))
	err := os.MkdirAll(filepath.Dir(location), 0o700)
	if err != nil {
		return "", fmt.Errorf("test volume: %w", err)
	}
	err = os.WriteFile(location, nil, 0o600)
	if err != nil {
		return "", fmt.Errorf("test volume: %w", err)
	}
	return location, nil
}

func (volume *directoryVolume) OpenFile(location string, write bool) (int64, error) {
	flags := os.O_RDONLY
	if write {
		flags = os.O_WRONLY | os.O_TRUNC
	}
	file, err := os.OpenFile(location, flags, 0o600)
	if err != nil {
		return -1, fmt.Errorf("test volume: %w", err)
	}
	defer func() { _ = file.Close() }()
	descriptor, err := syscall.Dup(int(file.Fd()))
	if err != nil {
		return -1, fmt.Errorf("test volume: %w", err)
	}
	return int64(descriptor), nil
}

func (volume *directoryVolume) Publish(string) error { return nil }

func (volume *directoryVolume) Remove(location string) error {
	volume.removed = append(volume.removed, location)
	err := os.Remove(location)
	if err != nil {
		return fmt.Errorf("test volume: %w", err)
	}
	return nil
}

func TestVolumeAdapterWritesAndReadsThroughFileDescriptors(t *testing.T) {
	adapter := volumeAdapter{volume: &directoryVolume{directory: t.TempDir()}}

	location, err := adapter.Create("Artist/Album/Song.opus", "audio/ogg")
	if err != nil {
		t.Fatal(err)
	}
	writer, err := adapter.OpenFile(location, true)
	if err != nil {
		t.Fatal(err)
	}
	_, err = writer.WriteString("tagged audio")
	if err != nil {
		t.Fatal(err)
	}
	err = writer.Close()
	if err != nil {
		t.Fatal(err)
	}
	reader, err := adapter.OpenFile(location, false)
	if err != nil {
		t.Fatal(err)
	}
	defer func() { _ = reader.Close() }()
	content, err := io.ReadAll(reader)
	if err != nil || string(content) != "tagged audio" {
		t.Errorf("read %q (err %v)", content, err)
	}
	_, err = adapter.OpenFile(filepath.Join(filepath.Dir(location), "missing.opus"), false)
	if err == nil {
		t.Error("opening a missing file succeeded")
	}
}

func TestDownloadLocationNeedsTheSharedFolderFromThePlatform(t *testing.T) {
	core, _ := openTestCore(t)

	err := core.SetDownloadLocation("public")
	if !errors.Is(err, download.ErrPublicUnavailable) {
		t.Fatalf("error = %v, want ErrPublicUnavailable", err)
	}
	status := decodeInto[download.LocationStatus](t, mustLocation(t, core))
	if status.Place != download.PlacePrivate || status.PublicAvailable {
		t.Errorf("status = %+v, want private without a shared folder", status)
	}

	core.SetDownloadVolume(&directoryVolume{directory: t.TempDir()})
	err = core.SetDownloadLocation("public")
	if err != nil {
		t.Fatal(err)
	}
	status = decodeInto[download.LocationStatus](t, mustLocation(t, core))
	if status.Place != download.PlacePublic || !status.PublicAvailable {
		t.Errorf("status = %+v, want public with a shared folder", status)
	}
}

func mustLocation(t *testing.T, core *Core) string {
	t.Helper()
	encoded, err := core.DownloadLocation()
	if err != nil {
		t.Fatal(err)
	}
	return encoded
}
