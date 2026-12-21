package download

import (
	"fmt"
	"os"

	"github.com/letsmoe/drift/core/audiotag"
	"github.com/letsmoe/drift/core/music"
)

const opusMimeType = `audio/ogg; codecs="opus"`

// taggedFile is a copy of a song's audio with tags written into it.
type taggedFile struct {
	path      string
	mimeType  string
	extension string
}

// tagSong writes a tagged copy of the song's audio next to its source: WebM
// becomes Ogg Opus and MP4 keeps its container. It fails with
// audiotag.ErrUnsupported for any other file.
func tagSong(song Song, tags audiotag.Tags) (taggedFile, error) {
	switch mediaType(song.MimeType) {
	case "audio/webm":
		return writeTagged(song.SourcePath, opusMimeType, ".opus", func(destination *os.File, source *os.File, _ int64) error {
			return audiotag.WebMToOpus(destination, source, tags)
		})
	case "audio/mp4":
		return writeTagged(song.SourcePath, song.MimeType, ".m4a", func(destination *os.File, source *os.File, size int64) error {
			return audiotag.TagMP4(destination, source, size, tags)
		})
	}
	return taggedFile{}, fmt.Errorf("%w: %s", audiotag.ErrUnsupported, song.MimeType)
}

func writeTagged(sourcePath, mimeType, extension string, write func(destination, source *os.File, size int64) error) (taggedFile, error) {
	source, err := os.Open(sourcePath)
	if err != nil {
		return taggedFile{}, fmt.Errorf("download: open %s: %w", sourcePath, err)
	}
	defer func() { _ = source.Close() }()
	info, err := source.Stat()
	if err != nil {
		return taggedFile{}, fmt.Errorf("download: stat %s: %w", sourcePath, err)
	}
	path := sourcePath + ".tagged"
	destination, err := os.OpenFile(path, os.O_WRONLY|os.O_CREATE|os.O_TRUNC, 0o600)
	if err != nil {
		return taggedFile{}, fmt.Errorf("download: create %s: %w", path, err)
	}
	writeErr := write(destination, source, info.Size())
	closeErr := destination.Close()
	if writeErr != nil || closeErr != nil {
		_ = os.Remove(path)
		return taggedFile{}, fmt.Errorf("download: tag %s: %w", sourcePath, errorsFirst(writeErr, closeErr))
	}
	return taggedFile{path: path, mimeType: mimeType, extension: extension}, nil
}

// tagsOf is what players show for a track, with the cover when there is one.
func tagsOf(track music.Track, coverPath string) audiotag.Tags {
	tags := audiotag.Tags{Title: track.Title, Cover: readCover(coverPath)}
	for _, artist := range track.Artists {
		if artist.Name != "" {
			tags.Artists = append(tags.Artists, artist.Name)
		}
	}
	if track.Album != nil {
		tags.Album = track.Album.Name
	}
	return tags
}

// readCover loads the cover for embedding; a missing or unreadable one is left out.
func readCover(path string) *audiotag.Cover {
	if path == "" {
		return nil
	}
	data, err := os.ReadFile(path)
	if err != nil {
		return nil
	}
	cover, err := audiotag.NewCover(data)
	if err != nil {
		return nil
	}
	return cover
}
