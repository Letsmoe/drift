package audiotag

import (
	"bytes"
	"encoding/binary"
	"fmt"
	"io"
	"strings"
)

const (
	mp4HeaderSize      = 8
	mp4LargeHeaderSize = 16

	dataTypeText = 1
	dataTypeJPEG = 13
	dataTypePNG  = 14
)

// mp4Box locates one box of the file.
type mp4Box struct {
	boxType string
	offset  int64
	size    int64
}

// TagMP4 copies an MP4 audio file (fragmented, as YouTube serves it, or not)
// and adds iTunes-style tags to its movie box: title, artists, album and
// cover. Existing tags are replaced. The media data is copied untouched.
func TagMP4(destination io.Writer, source io.ReaderAt, size int64, tags Tags) error {
	boxes, err := readTopLevelBoxes(source, size)
	if err != nil {
		return err
	}
	movieIndex := indexOfMovieBox(boxes)
	if movieIndex < 0 {
		return fmt.Errorf("%w: no moov box", ErrUnsupported)
	}
	movie, err := readBox(source, boxes[movieIndex])
	if err != nil {
		return err
	}
	tagged, err := taggedMovie(movie, boxes, movieIndex, tags)
	if err != nil {
		return err
	}
	return copyAround(destination, source, boxes[movieIndex], tagged)
}

func readTopLevelBoxes(source io.ReaderAt, size int64) ([]mp4Box, error) {
	var boxes []mp4Box
	for offset := int64(0); offset < size; {
		box, err := readBoxHeader(source, offset, size)
		if err != nil {
			return nil, err
		}
		boxes = append(boxes, box)
		offset += box.size
	}
	return boxes, nil
}

func readBoxHeader(source io.ReaderAt, offset, limit int64) (mp4Box, error) {
	header := make([]byte, mp4LargeHeaderSize)
	read, err := source.ReadAt(header, offset)
	if read < mp4HeaderSize {
		return mp4Box{}, fmt.Errorf("%w: truncated box header: %w", ErrUnsupported, err)
	}
	size := int64(binary.BigEndian.Uint32(header))
	switch {
	case size == 0:
		size = limit - offset
	case size == 1 && read >= mp4LargeHeaderSize:
		size = int64(binary.BigEndian.Uint64(header[mp4HeaderSize:]))
	}
	if size < mp4HeaderSize || offset+size > limit {
		return mp4Box{}, fmt.Errorf("%w: box of %d bytes", ErrUnsupported, size)
	}
	return mp4Box{boxType: string(header[4:8]), offset: offset, size: size}, nil
}

func readBox(source io.ReaderAt, box mp4Box) ([]byte, error) {
	data := make([]byte, box.size)
	_, err := source.ReadAt(data, box.offset)
	if err != nil {
		return nil, fmt.Errorf("%w: read %s box: %w", ErrUnsupported, box.boxType, err)
	}
	return data, nil
}

func indexOfMovieBox(boxes []mp4Box) int {
	for index, box := range boxes {
		if box.boxType == "moov" {
			return index
		}
	}
	return -1
}

// taggedMovie rebuilds the movie box with the new tags and, when the media
// data comes after it, moves the chunk offsets by the added size.
func taggedMovie(movie []byte, boxes []mp4Box, movieIndex int, tags Tags) ([]byte, error) {
	headerLength := movieHeaderLength(movie)
	children, err := splitBoxes(movie[headerLength:])
	if err != nil {
		return nil, err
	}
	kept := withoutBoxes(children, "udta")
	rebuilt := append(joinBoxes(kept), tagsBox(tags)...)
	added := int64(len(rebuilt)+mp4HeaderSize) - int64(len(movie))
	if mediaFollowsMovie(boxes, movieIndex) && added != 0 {
		err = shiftChunkOffsets(rebuilt, added)
		if err != nil {
			return nil, err
		}
	}
	return makeBox("moov", rebuilt), nil
}

func movieHeaderLength(movie []byte) int {
	if binary.BigEndian.Uint32(movie) == 1 {
		return mp4LargeHeaderSize
	}
	return mp4HeaderSize
}

func mediaFollowsMovie(boxes []mp4Box, movieIndex int) bool {
	for _, box := range boxes[movieIndex+1:] {
		if box.boxType == "mdat" {
			return true
		}
	}
	return false
}

// splitBoxes cuts the payload of a container box into its children.
func splitBoxes(payload []byte) ([][]byte, error) {
	var children [][]byte
	for len(payload) > 0 {
		if len(payload) < mp4HeaderSize {
			return nil, fmt.Errorf("%w: truncated child box", ErrUnsupported)
		}
		size := int(binary.BigEndian.Uint32(payload))
		if size < mp4HeaderSize || size > len(payload) {
			return nil, fmt.Errorf("%w: child box of %d bytes", ErrUnsupported, size)
		}
		children = append(children, payload[:size])
		payload = payload[size:]
	}
	return children, nil
}

func withoutBoxes(children [][]byte, boxType string) [][]byte {
	var kept [][]byte
	for _, child := range children {
		if string(child[4:8]) != boxType {
			kept = append(kept, child)
		}
	}
	return kept
}

func joinBoxes(children [][]byte) []byte {
	return bytes.Join(children, nil)
}

func makeBox(boxType string, payloads ...[]byte) []byte {
	payload := bytes.Join(payloads, nil)
	box := make([]byte, mp4HeaderSize, mp4HeaderSize+len(payload))
	binary.BigEndian.PutUint32(box, uint32(mp4HeaderSize+len(payload)))
	copy(box[4:], boxType)
	return append(box, payload...)
}

// tagsBox is udta/meta/ilst, the place iTunes and every other player looks.
func tagsBox(tags Tags) []byte {
	var items [][]byte
	items = appendTextItem(items, "\xa9nam", tags.Title)
	items = appendTextItem(items, "\xa9ART", strings.Join(tags.Artists, ", "))
	items = appendTextItem(items, "aART", firstOf(tags.Artists))
	items = appendTextItem(items, "\xa9alb", tags.Album)
	items = appendCoverItem(items, tags.Cover)
	handler := makeBox("hdlr", make([]byte, 8), []byte("mdir"), []byte("appl"), make([]byte, 9))
	list := makeBox("ilst", items...)
	meta := makeBox("meta", make([]byte, 4), handler, list)
	return makeBox("udta", meta)
}

func firstOf(values []string) string {
	if len(values) == 0 {
		return ""
	}
	return values[0]
}

func appendTextItem(items [][]byte, name, value string) [][]byte {
	if value == "" {
		return items
	}
	return append(items, makeBox(name, dataBox(dataTypeText, []byte(value))))
}

func appendCoverItem(items [][]byte, cover *Cover) [][]byte {
	if cover == nil {
		return items
	}
	dataType := uint32(dataTypeJPEG)
	if cover.MimeType == "image/png" {
		dataType = dataTypePNG
	}
	return append(items, makeBox("covr", dataBox(dataType, cover.Data)))
}

// dataBox is the `data` box of an ilst item: a type, a locale and the value.
func dataBox(dataType uint32, value []byte) []byte {
	header := make([]byte, 8)
	binary.BigEndian.PutUint32(header, dataType)
	return makeBox("data", header, value)
}

// copyAround writes the file with the movie box swapped for replacement.
func copyAround(destination io.Writer, source io.ReaderAt, movie mp4Box, replacement []byte) error {
	_, err := io.Copy(destination, io.NewSectionReader(source, 0, movie.offset))
	if err != nil {
		return fmt.Errorf("audiotag: copy boxes before moov: %w", err)
	}
	_, err = destination.Write(replacement)
	if err != nil {
		return fmt.Errorf("audiotag: write moov: %w", err)
	}
	rest := movie.offset + movie.size
	_, err = io.Copy(destination, io.NewSectionReader(source, rest, 1<<62))
	if err != nil {
		return fmt.Errorf("audiotag: copy boxes after moov: %w", err)
	}
	return nil
}

// shiftChunkOffsets adds delta to every chunk offset (stco and co64) below the
// movie's tracks, in place, because the media data moved by that much.
func shiftChunkOffsets(movieChildren []byte, delta int64) error {
	return shiftIn(movieChildren, []string{"trak", "mdia", "minf", "stbl"}, delta)
}

// shiftIn walks down the containers named in path (every match at each level)
// and shifts the offset tables of the last one.
func shiftIn(payload []byte, path []string, delta int64) error {
	children, err := splitBoxes(payload)
	if err != nil {
		return err
	}
	if len(path) == 0 {
		shiftOffsetTables(children, delta)
		return nil
	}
	for _, child := range children {
		if string(child[4:8]) != path[0] {
			continue
		}
		err = shiftIn(child[mp4HeaderSize:], path[1:], delta)
		if err != nil {
			return err
		}
	}
	return nil
}

func shiftOffsetTables(boxes [][]byte, delta int64) {
	for _, box := range boxes {
		switch string(box[4:8]) {
		case "stco":
			shiftTable(box, 4, delta)
		case "co64":
			shiftTable(box, 8, delta)
		}
	}
}

// shiftTable shifts the entries of a chunk offset box: version and flags, an
// entry count, then entries of entryWidth bytes.
func shiftTable(box []byte, entryWidth int, delta int64) {
	const tableStart = mp4HeaderSize + 8
	count := int(binary.BigEndian.Uint32(box[mp4HeaderSize+4:]))
	for index := range count {
		position := tableStart + index*entryWidth
		if position+entryWidth > len(box) {
			return
		}
		if entryWidth == 4 {
			value := int64(binary.BigEndian.Uint32(box[position:])) + delta
			binary.BigEndian.PutUint32(box[position:], uint32(value))
			continue
		}
		value := int64(binary.BigEndian.Uint64(box[position:])) + delta
		binary.BigEndian.PutUint64(box[position:], uint64(value))
	}
}
