package download

import (
	"bytes"
	"errors"
	"io/fs"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/letsmoe/drift/core/music"
)

func songWithSource(t *testing.T, directory, videoID, mimeType string, content []byte) Song {
	t.Helper()
	err := os.MkdirAll(directory, 0o700)
	if err != nil {
		t.Fatal(err)
	}
	source := filepath.Join(directory, videoID+audioExtension(mimeType)+".part")
	err = os.WriteFile(source, content, 0o600)
	if err != nil {
		t.Fatal(err)
	}
	track := music.Track{
		VideoID: videoID,
		Title:   "Ray Of Sun",
		Artists: []music.Artist{{Name: "Sub Focus"}, {Name: "Dimension"}},
		Album:   &music.Album{Name: "Portals"},
	}
	return Song{Track: track, SourcePath: source, MimeType: mimeType}
}

func TestPrivateStorageKeepsTheFileUnderItsVideoID(t *testing.T) {
	directory := t.TempDir()
	storage := privateStorage{directory: directory}
	song := songWithSource(t, directory, "abc", `audio/webm; codecs="opus"`, []byte("audio"))

	stored, err := storage.Put(t.Context(), song)
	if err != nil {
		t.Fatal(err)
	}

	if stored.Location != filepath.Join(directory, "abc.webm") || stored.SizeBytes != 5 {
		t.Errorf("stored = %+v", stored)
	}
	size, err := storage.Size(stored.Location)
	if err != nil || size != 5 {
		t.Errorf("size = %d, err %v", size, err)
	}
	err = storage.Remove(stored.Location)
	if err != nil {
		t.Fatal(err)
	}
	_, err = storage.Size(stored.Location)
	if !errors.Is(err, fs.ErrNotExist) {
		t.Errorf("size after removal: %v, want not-exist", err)
	}
	err = storage.Remove(stored.Location)
	if err != nil {
		t.Errorf("removing a file that is gone failed: %v", err)
	}
}

func TestPublicStorageRemuxesWebMIntoTaggedOpusUnderArtistAndAlbum(t *testing.T) {
	directory := t.TempDir()
	volume := newFakeVolume(t)
	storage := newPublicStorage(volume, testLogger())
	song := songWithSource(t, directory, "abc", `audio/webm; codecs="opus"`, readTestdata(t, "sample.webm"))

	stored, err := storage.Put(t.Context(), song)
	if err != nil {
		t.Fatal(err)
	}

	names := volume.published()
	if len(names) != 1 || names[0] != "Sub Focus/Portals/Ray Of Sun.opus" {
		t.Fatalf("published = %v", names)
	}
	content := volume.content(t, names[0])
	if !bytes.HasPrefix(content, []byte("OggS")) || !bytes.Contains(content, []byte("OpusTags")) {
		t.Error("the stored file is not Ogg Opus with tags")
	}
	if !bytes.Contains(content, []byte("TITLE=Ray Of Sun")) || !bytes.Contains(content, []byte("ARTIST=Sub Focus, Dimension")) {
		t.Error("title and artists are not in the file's comments")
	}
	if stored.SizeBytes != int64(len(content)) || mediaType(stored.MimeType) != "audio/ogg" {
		t.Errorf("stored = %+v for %d bytes", stored, len(content))
	}
	opened, err := storage.Open(stored.Location)
	if err != nil {
		t.Fatal(err)
	}
	_ = opened.Close()
	if _, err = os.Stat(song.SourcePath); err != nil {
		t.Errorf("the source file must stay for the caller: %v", err)
	}
	if _, err = os.Stat(song.SourcePath + ".tagged"); err == nil {
		t.Error("the tagged temporary file was left behind")
	}
}

func TestPublicStorageTagsMP4InPlaceOfItsContainer(t *testing.T) {
	directory := t.TempDir()
	volume := newFakeVolume(t)
	storage := newPublicStorage(volume, testLogger())
	song := songWithSource(t, directory, "abc", `audio/mp4; codecs="mp4a.40.2"`, readTestdata(t, "sample_fragmented.m4a"))

	stored, err := storage.Put(t.Context(), song)
	if err != nil {
		t.Fatal(err)
	}

	names := volume.published()
	if len(names) != 1 || names[0] != "Sub Focus/Portals/Ray Of Sun.m4a" {
		t.Fatalf("published = %v", names)
	}
	if !bytes.Contains(volume.content(t, names[0]), []byte("Ray Of Sun")) || stored.MimeType != song.MimeType {
		t.Errorf("title missing from the MP4 or mime changed to %q", stored.MimeType)
	}
}

func TestPublicStorageKeepsAudioItCannotTagInsteadOfFailing(t *testing.T) {
	directory := t.TempDir()
	volume := newFakeVolume(t)
	storage := newPublicStorage(volume, testLogger())
	song := songWithSource(t, directory, "abc", `audio/webm; codecs="opus"`, []byte("not really a webm file"))

	_, err := storage.Put(t.Context(), song)
	if err != nil {
		t.Fatal(err)
	}

	names := volume.published()
	if len(names) != 1 || names[0] != "Sub Focus/Portals/Ray Of Sun.webm" {
		t.Errorf("published = %v, want the untagged file under its own extension", names)
	}
}

func TestPublicStorageKeepsTwoSongsWithTheSameNames(t *testing.T) {
	directory := t.TempDir()
	volume := newFakeVolume(t)
	storage := newPublicStorage(volume, testLogger())
	first := songWithSource(t, directory, "one", "audio/webm", []byte("first"))
	second := songWithSource(t, directory, "two", "audio/webm", []byte("second"))

	for _, song := range []Song{first, second} {
		_, err := storage.Put(t.Context(), song)
		if err != nil {
			t.Fatal(err)
		}
	}

	names := volume.published()
	if len(names) != 2 || names[0] != "Sub Focus/Portals/Ray Of Sun (1).webm" || names[1] != "Sub Focus/Portals/Ray Of Sun.webm" {
		t.Errorf("published = %v, want both kept under different names", names)
	}
}

func TestPublicStorageLeavesNothingBehindWhenTheVolumeFails(t *testing.T) {
	directory := t.TempDir()
	volume := newFakeVolume(t)
	storage := newPublicStorage(volume, testLogger())

	volume.failCreateAfter = 0
	_, err := storage.Put(t.Context(), songWithSource(t, directory, "abc", "audio/webm", []byte("audio")))
	if !errors.Is(err, errVolumeFull) {
		t.Errorf("error = %v, want the volume's", err)
	}
	if volume.fileCount() != 0 {
		t.Errorf("%d files left in the volume", volume.fileCount())
	}
}

func TestPublicFileIsHiddenUntilItIsComplete(t *testing.T) {
	volume := newFakeVolume(t)
	location, err := volume.Create("Artist/Song.opus", "audio/ogg")
	if err != nil {
		t.Fatal(err)
	}
	if len(volume.published()) != 0 {
		t.Fatal("a created file is visible before it is published")
	}
	err = volume.Publish(location)
	if err != nil || len(volume.published()) != 1 {
		t.Errorf("published = %v, err %v", volume.published(), err)
	}
}

func TestPublicRelativePath(t *testing.T) {
	artist := func(names ...string) []music.Artist {
		var artists []music.Artist
		for _, name := range names {
			artists = append(artists, music.Artist{Name: name})
		}
		return artists
	}
	tests := []struct {
		name  string
		track music.Track
		want  string
	}{
		{"artist, album and title", music.Track{Title: "Ray Of Sun", Artists: artist("Sub Focus", "Dimension"), Album: &music.Album{Name: "Portals"}}, "Sub Focus/Portals/Ray Of Sun.opus"},
		{"no album", music.Track{Title: "Single", Artists: artist("Band")}, "Band/Single.opus"},
		{"blank album", music.Track{Title: "Single", Artists: artist("Band"), Album: &music.Album{Name: "  "}}, "Band/Single.opus"},
		{"no artist", music.Track{Title: "Song"}, "Unknown Artist/Song.opus"},
		{"blank first artist", music.Track{Title: "Song", Artists: artist("", "Real")}, "Real/Song.opus"},
		{"no title", music.Track{Artists: artist("Band")}, "Band/Untitled.opus"},
		{"separators", music.Track{Title: "A/B: C?", Artists: artist("AC/DC"), Album: &music.Album{Name: `Back "In" Black`}}, "AC_DC/Back _In_ Black/A_B_ C_.opus"},
		{"only dots", music.Track{Title: "...", Artists: artist(".."), Album: &music.Album{Name: "."}}, "Unknown Artist/Untitled.opus"},
		{"spaces and dots at the ends", music.Track{Title: "  Song. ", Artists: artist(" Band ")}, "Band/Song.opus"},
		{"control characters", music.Track{Title: "Line\none\ttwo", Artists: artist("Band")}, "Band/Line_one_two.opus"},
		{"accents and other scripts", music.Track{Title: "Über 夜", Artists: artist("Beyoncé")}, "Beyoncé/Über 夜.opus"},
	}
	for _, test := range tests {
		t.Run(test.name, func(t *testing.T) {
			if got := publicRelativePath(test.track, ".opus"); got != test.want {
				t.Errorf("path = %q, want %q", got, test.want)
			}
		})
	}
}

func TestPublicRelativePathCutsLongNamesOnACharacterBoundary(t *testing.T) {
	long := strings.Repeat("夜", 200)

	got := publicRelativePath(music.Track{Title: long, Artists: []music.Artist{{Name: "Band"}}}, ".opus")

	name := strings.TrimPrefix(got, "Band/")
	if len(name) > maxNameBytes+len(".opus") || !strings.HasSuffix(name, ".opus") {
		t.Errorf("name is %d bytes: %q", len(name), name)
	}
	if strings.ContainsRune(name, '�') {
		t.Error("a character was cut in half")
	}
}
