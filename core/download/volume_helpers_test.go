package download

import (
	"errors"
	"fmt"
	"io"
	"log/slog"
	"os"
	"path"
	"path/filepath"
	"slices"
	"strings"
	"sync"
	"testing"

	"github.com/letsmoe/drift/core/stream"
)

var errVolumeFull = errors.New("volume is full")

func testLogger() *slog.Logger {
	return slog.New(slog.DiscardHandler)
}

// fakeVolume is a shared folder kept in a temporary directory. It names files
// like Android's media store: a taken name gets " (1)" before the extension, and
// a file is invisible until it is published.
type fakeVolume struct {
	directory string

	mutex sync.Mutex
	count int
	files map[string]*volumeFile
	// failCreateAfter makes every Create after that many succeed with errVolumeFull; -1 never fails.
	failCreateAfter int
	creates         int
}

type volumeFile struct {
	relativePath string
	mimeType     string
	diskPath     string
	published    bool
}

func newFakeVolume(t *testing.T) *fakeVolume {
	t.Helper()
	return &fakeVolume{directory: t.TempDir(), files: map[string]*volumeFile{}, failCreateAfter: -1}
}

func (volume *fakeVolume) Create(relativePath, mimeType string) (string, error) {
	volume.mutex.Lock()
	defer volume.mutex.Unlock()
	if volume.failCreateAfter >= 0 && volume.creates >= volume.failCreateAfter {
		return "", errVolumeFull
	}
	volume.creates++
	volume.count++
	location := fmt.Sprintf("volume-%d", volume.count)
	volume.files[location] = &volumeFile{
		relativePath: volume.freeName(relativePath),
		mimeType:     mimeType,
		diskPath:     filepath.Join(volume.directory, location),
	}
	file, err := os.Create(volume.files[location].diskPath)
	if err != nil {
		return "", fmt.Errorf("fake volume: %w", err)
	}
	_ = file.Close()
	return location, nil
}

func (volume *fakeVolume) freeName(relativePath string) string {
	candidate := relativePath
	extension := path.Ext(relativePath)
	stem := strings.TrimSuffix(relativePath, extension)
	for number := 1; volume.nameTaken(candidate); number++ {
		candidate = fmt.Sprintf("%s (%d)%s", stem, number, extension)
	}
	return candidate
}

func (volume *fakeVolume) nameTaken(relativePath string) bool {
	for _, file := range volume.files {
		if file.relativePath == relativePath {
			return true
		}
	}
	return false
}

func (volume *fakeVolume) OpenFile(location string, write bool) (*os.File, error) {
	volume.mutex.Lock()
	file, found := volume.files[location]
	volume.mutex.Unlock()
	if !found {
		return nil, os.ErrNotExist
	}
	flags := os.O_RDONLY
	if write {
		flags = os.O_WRONLY | os.O_TRUNC
	}
	opened, err := os.OpenFile(file.diskPath, flags, 0o600)
	if err != nil {
		return nil, fmt.Errorf("fake volume: %w", err)
	}
	return opened, nil
}

func (volume *fakeVolume) Publish(location string) error {
	volume.mutex.Lock()
	defer volume.mutex.Unlock()
	file, found := volume.files[location]
	if !found {
		return os.ErrNotExist
	}
	file.published = true
	return nil
}

func (volume *fakeVolume) Remove(location string) error {
	volume.mutex.Lock()
	defer volume.mutex.Unlock()
	file, found := volume.files[location]
	if !found {
		return nil
	}
	delete(volume.files, location)
	err := os.Remove(file.diskPath)
	if err != nil {
		return fmt.Errorf("fake volume: %w", err)
	}
	return nil
}

// published lists the names of the files other apps can see, sorted.
func (volume *fakeVolume) published() []string {
	volume.mutex.Lock()
	defer volume.mutex.Unlock()
	var names []string
	for _, file := range volume.files {
		if file.published {
			names = append(names, file.relativePath)
		}
	}
	slices.Sort(names)
	return names
}

// fileCount is every file, published or not.
func (volume *fakeVolume) fileCount() int {
	volume.mutex.Lock()
	defer volume.mutex.Unlock()
	return len(volume.files)
}

func (volume *fakeVolume) content(t *testing.T, relativePath string) []byte {
	t.Helper()
	volume.mutex.Lock()
	defer volume.mutex.Unlock()
	for _, file := range volume.files {
		if file.relativePath == relativePath {
			data, err := os.ReadFile(file.diskPath)
			if err != nil {
				t.Fatal(err)
			}
			return data
		}
	}
	t.Fatalf("no file %q in the volume; have %v", relativePath, volume.files)
	return nil
}

// readLocal reads everything the proxy would serve for a local file.
func readLocal(t *testing.T, file stream.LocalFile) []byte {
	t.Helper()
	opened, err := file.Open()
	if err != nil {
		t.Fatal(err)
	}
	defer func() { _ = opened.Close() }()
	data, err := io.ReadAll(opened)
	if err != nil {
		t.Fatal(err)
	}
	return data
}

func readTestdata(t *testing.T, name string) []byte {
	t.Helper()
	data, err := os.ReadFile(filepath.Join("..", "audiotag", "testdata", name))
	if err != nil {
		t.Fatal(err)
	}
	return data
}
