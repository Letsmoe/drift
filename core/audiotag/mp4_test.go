package audiotag

import (
	"bytes"
	"encoding/binary"
	"errors"
	"testing"
)

// findBox returns the payload of the box at path inside data, which is a
// sequence of boxes; meta boxes skip their four bytes of version and flags.
func findBox(t *testing.T, data []byte, path ...string) []byte {
	t.Helper()
	for _, name := range path {
		children, err := splitBoxes(data)
		if err != nil {
			t.Fatal(err)
		}
		var found []byte
		for _, child := range children {
			if string(child[4:8]) == name {
				found = child[mp4HeaderSize:]
			}
		}
		if found == nil {
			t.Fatalf("no %s box on the way to %v", name, path)
		}
		data = found
		if name == "meta" {
			data = data[4:]
		}
	}
	return data
}

func tagMP4Fixture(t *testing.T, name string, tags Tags) (original, tagged []byte) {
	t.Helper()
	original = readFixture(t, name)
	var output bytes.Buffer
	err := TagMP4(&output, bytes.NewReader(original), int64(len(original)), tags)
	if err != nil {
		t.Fatal(err)
	}
	return original, output.Bytes()
}

func itemText(t *testing.T, ilst []byte, name string) string {
	t.Helper()
	item := findBox(t, ilst, name, "data")
	return string(item[8:])
}

func TestTagMP4WritesIlstItems(t *testing.T) {
	cover, err := NewCover(readFixture(t, "cover.jpg"))
	if err != nil {
		t.Fatal(err)
	}
	tags := Tags{Title: "Ray Of Sun", Artists: []string{"Sub Focus", "Dimension"}, Album: "Portals", Cover: cover}
	_, tagged := tagMP4Fixture(t, "sample_fragmented.m4a", tags)

	ilst := findBox(t, tagged, "moov", "udta", "meta", "ilst")

	if got := itemText(t, ilst, "\xa9nam"); got != "Ray Of Sun" {
		t.Errorf("title = %q", got)
	}
	if got := itemText(t, ilst, "\xa9ART"); got != "Sub Focus, Dimension" {
		t.Errorf("artist = %q", got)
	}
	if got := itemText(t, ilst, "\xa9alb"); got != "Portals" {
		t.Errorf("album = %q", got)
	}
	coverData := findBox(t, ilst, "covr", "data")
	if binary.BigEndian.Uint32(coverData) != dataTypeJPEG || !bytes.Equal(coverData[8:], cover.Data) {
		t.Errorf("cover is not stored as the JPEG that was given")
	}
}

func TestTagMP4LeavesTheMediaDataUntouched(t *testing.T) {
	original, tagged := tagMP4Fixture(t, "sample_fragmented.m4a", Tags{Title: "Song"})

	originalBoxes, err := readTopLevelBoxes(bytes.NewReader(original), int64(len(original)))
	if err != nil {
		t.Fatal(err)
	}
	taggedBoxes, err := readTopLevelBoxes(bytes.NewReader(tagged), int64(len(tagged)))
	if err != nil {
		t.Fatal(err)
	}
	originalMovie := originalBoxes[indexOfMovieBox(originalBoxes)]
	taggedMovie := taggedBoxes[indexOfMovieBox(taggedBoxes)]
	if !bytes.Equal(original[originalMovie.offset+originalMovie.size:], tagged[taggedMovie.offset+taggedMovie.size:]) {
		t.Error("the boxes after moov changed")
	}
	if !bytes.Equal(original[:originalMovie.offset], tagged[:taggedMovie.offset]) {
		t.Error("the boxes before moov changed")
	}
}

func TestTagMP4MovesChunkOffsetsWhenMediaFollowsTheMovieBox(t *testing.T) {
	original, tagged := tagMP4Fixture(t, "sample_faststart.m4a", Tags{Title: "A long enough title to move things", Artists: []string{"Someone"}})

	firstOffset := func(file []byte) uint32 {
		table := findBox(t, file, "moov", "trak", "mdia", "minf", "stbl", "stco")
		return binary.BigEndian.Uint32(table[8:])
	}
	oldOffset, newOffset := firstOffset(original), firstOffset(tagged)
	if newOffset <= oldOffset {
		t.Fatalf("offset went from %d to %d, want it to move by the added size", oldOffset, newOffset)
	}
	const sampleBytes = 32
	if !bytes.Equal(original[oldOffset:oldOffset+sampleBytes], tagged[newOffset:newOffset+sampleBytes]) {
		t.Error("the shifted chunk offset does not point at the same audio")
	}
}

func TestTagMP4ReplacesExistingTags(t *testing.T) {
	_, once := tagMP4Fixture(t, "sample_faststart.m4a", Tags{Title: "First"})
	var twice bytes.Buffer
	err := TagMP4(&twice, bytes.NewReader(once), int64(len(once)), Tags{Title: "Second"})
	if err != nil {
		t.Fatal(err)
	}

	ilst := findBox(t, twice.Bytes(), "moov", "udta", "meta", "ilst")
	if got := itemText(t, ilst, "\xa9nam"); got != "Second" {
		t.Errorf("title = %q after tagging twice", got)
	}
	moov := findBox(t, twice.Bytes(), "moov")
	children, _ := splitBoxes(moov)
	userData := 0
	for _, child := range children {
		if string(child[4:8]) == "udta" {
			userData++
		}
	}
	if userData != 1 {
		t.Errorf("%d udta boxes, want 1", userData)
	}
}

func TestTagMP4RejectsAFileWithoutAMovieBox(t *testing.T) {
	data := makeBox("ftyp", []byte("M4A \x00\x00\x00\x00"))
	err := TagMP4(&bytes.Buffer{}, bytes.NewReader(data), int64(len(data)), Tags{})
	if !errors.Is(err, ErrUnsupported) {
		t.Errorf("error = %v, want ErrUnsupported", err)
	}
}

func TestNewCoverTurnsWebPIntoJPEGAndKeepsJPEG(t *testing.T) {
	jpegData := readFixture(t, "cover.jpg")
	kept, err := NewCover(jpegData)
	if err != nil || kept.MimeType != "image/jpeg" || !bytes.Equal(kept.Data, jpegData) {
		t.Errorf("jpeg cover = %+v, err %v", kept, err)
	}
	converted, err := NewCover(readFixture(t, "cover.webp"))
	if err != nil {
		t.Fatal(err)
	}
	if converted.MimeType != "image/jpeg" || converted.Width != 48 || !bytes.HasPrefix(converted.Data, []byte{0xff, 0xd8}) {
		t.Errorf("webp cover became %s, %dx%d", converted.MimeType, converted.Width, converted.Height)
	}
	_, err = NewCover([]byte("not an image"))
	if err == nil {
		t.Error("garbage accepted as a cover")
	}
}
