package exports

import (
	"archive/zip"
	"bytes"
	"fmt"
	"io"
	"io/fs"
	"os"
	"path/filepath"
	"strings"
)

const (
	// maxFileBytes bounds one data file read from an export.
	maxFileBytes = 256 << 20
	// maxArchiveDepth is how many zips inside zips are opened: Apple's export
	// comes as a zip holding another zip.
	maxArchiveDepth = 2
)

// namedFile is one data file of an export with its base name.
type namedFile struct {
	name string
	data []byte
}

// readFiles collects the files wanted(base name) accepts from a zip, a folder
// or a single file. Zips inside zips are opened too.
func readFiles(path string, wanted func(name string) bool) ([]namedFile, error) {
	info, err := os.Stat(path)
	if err != nil {
		return nil, fmt.Errorf("exports: open %s: %w", filepath.Base(path), err)
	}
	if info.IsDir() {
		return readFolder(path, wanted)
	}
	if isZip(path) {
		return readZipFile(path, wanted)
	}
	data, err := os.ReadFile(path)
	if err != nil {
		return nil, fmt.Errorf("exports: read %s: %w", filepath.Base(path), err)
	}
	return []namedFile{{name: filepath.Base(path), data: data}}, nil
}

func isZip(name string) bool {
	return strings.EqualFold(filepath.Ext(name), ".zip")
}

func readFolder(root string, wanted func(name string) bool) ([]namedFile, error) {
	files := []namedFile{}
	err := filepath.WalkDir(root, func(path string, entry fs.DirEntry, walkErr error) error {
		if walkErr != nil {
			return walkErr
		}
		if entry.IsDir() {
			return nil
		}
		if isZip(entry.Name()) {
			nested, err := readZipFile(path, wanted)
			files = append(files, nested...)
			return err
		}
		if !wanted(entry.Name()) {
			return nil
		}
		data, err := os.ReadFile(path)
		if err != nil {
			return fmt.Errorf("read %s: %w", entry.Name(), err)
		}
		files = append(files, namedFile{name: entry.Name(), data: data})
		return nil
	})
	if err != nil {
		return nil, fmt.Errorf("exports: read folder: %w", err)
	}
	return files, nil
}

func readZipFile(path string, wanted func(name string) bool) ([]namedFile, error) {
	archive, err := zip.OpenReader(path)
	if err != nil {
		return nil, fmt.Errorf("exports: open zip %s: %w", filepath.Base(path), err)
	}
	defer func() { _ = archive.Close() }()
	return readArchive(&archive.Reader, wanted, 1)
}

func readArchive(archive *zip.Reader, wanted func(name string) bool, depth int) ([]namedFile, error) {
	files := []namedFile{}
	for _, entry := range archive.File {
		if entry.FileInfo().IsDir() {
			continue
		}
		name := filepath.Base(entry.Name)
		if isZip(name) && depth < maxArchiveDepth {
			nested, err := readNestedArchive(entry, wanted, depth+1)
			if err != nil {
				return nil, err
			}
			files = append(files, nested...)
			continue
		}
		if !wanted(name) {
			continue
		}
		data, err := readEntry(entry)
		if err != nil {
			return nil, err
		}
		files = append(files, namedFile{name: name, data: data})
	}
	return files, nil
}

func readNestedArchive(entry *zip.File, wanted func(name string) bool, depth int) ([]namedFile, error) {
	data, err := readEntry(entry)
	if err != nil {
		return nil, err
	}
	nested, err := zip.NewReader(bytes.NewReader(data), int64(len(data)))
	if err != nil {
		return nil, fmt.Errorf("exports: open zip %s: %w", entry.Name, err)
	}
	return readArchive(nested, wanted, depth)
}

func readEntry(entry *zip.File) ([]byte, error) {
	reader, err := entry.Open()
	if err != nil {
		return nil, fmt.Errorf("exports: open %s: %w", entry.Name, err)
	}
	defer func() { _ = reader.Close() }()
	data, err := io.ReadAll(io.LimitReader(reader, maxFileBytes))
	if err != nil {
		return nil, fmt.Errorf("exports: read %s: %w", entry.Name, err)
	}
	return data, nil
}
