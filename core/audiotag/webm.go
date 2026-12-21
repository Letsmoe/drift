package audiotag

import (
	"bufio"
	"errors"
	"fmt"
	"io"
	"math/bits"
)

// Matroska element IDs, with their length marker kept as in the specification.
const (
	idSegment     = 0x18538067
	idTracks      = 0x1654AE6B
	idTrackEntry  = 0xAE
	idTrackNumber = 0xD7
	idCodecID     = 0x86
	idCodecData   = 0x63A2
	idCluster     = 0x1F43B675
	idSimpleBlock = 0xA3
	idBlockGroup  = 0xA0
	idBlock       = 0xA1
)

// maxPayload bounds what one element may ask to be read into memory.
const maxPayload = 32 << 20

const opusCodecID = "A_OPUS"

var errTruncated = fmt.Errorf("%w: truncated WebM", ErrUnsupported)

// webmElement is the header of one EBML element; size is -1 when unknown.
type webmElement struct {
	id   uint32
	size int64
}

// opusTrack is the Opus audio track found in the file.
type opusTrack struct {
	number uint64
	head   []byte
}

// opusSink receives what a WebM file holds: first the track, then every Opus
// packet of it in order.
type opusSink interface {
	track(track opusTrack) error
	packet(data []byte) error
}

// webmParser reads the Opus track and its packets from a Matroska stream.
type webmParser struct {
	reader *bufio.Reader
	offset int64
	sink   opusSink
	audio  opusTrack
	found  bool
}

// parseWebMOpus walks the file once, front to back, and hands the sink the
// Opus track and its packets.
func parseWebMOpus(source io.Reader, sink opusSink) error {
	parser := &webmParser{reader: bufio.NewReaderSize(source, 64<<10), sink: sink}
	err := parser.walk(-1, parser.visitTopLevel)
	if err != nil {
		return err
	}
	if !parser.found {
		return fmt.Errorf("%w: no Opus track", ErrUnsupported)
	}
	return nil
}

// walk reads the elements up to end (-1 for the rest of the stream) and calls
// visit for each. visit reports whether it consumed the payload; otherwise the
// payload is skipped.
func (parser *webmParser) walk(end int64, visit func(webmElement) (bool, error)) error {
	for end < 0 || parser.offset < end {
		element, err := parser.readElement()
		if errors.Is(err, io.EOF) && end < 0 {
			return nil
		}
		if err != nil {
			return err
		}
		consumed, err := visit(element)
		if err != nil {
			return err
		}
		if !consumed {
			err = parser.skip(element.size)
			if err != nil {
				return err
			}
		}
	}
	return nil
}

func (parser *webmParser) visitTopLevel(element webmElement) (bool, error) {
	if element.id != idSegment {
		return false, nil
	}
	err := parser.walk(parser.endOf(element), parser.visitSegment)
	return true, err
}

func (parser *webmParser) visitSegment(element webmElement) (bool, error) {
	switch element.id {
	case idTracks:
		return true, parser.walk(parser.endOf(element), parser.visitTracks)
	case idCluster:
		if element.size < 0 {
			return false, fmt.Errorf("%w: cluster of unknown size", ErrUnsupported)
		}
		return true, parser.walk(parser.endOf(element), parser.visitCluster)
	}
	return false, nil
}

func (parser *webmParser) visitTracks(element webmElement) (bool, error) {
	if element.id != idTrackEntry {
		return false, nil
	}
	return true, parser.readTrackEntry(element)
}

func (parser *webmParser) readTrackEntry(element webmElement) error {
	var entry struct {
		number  uint64
		codecID string
		private []byte
	}
	err := parser.walk(parser.endOf(element), func(child webmElement) (bool, error) {
		payload, err := parser.payloadOf(child, idTrackNumber, idCodecID, idCodecData)
		if err != nil || payload == nil {
			return payload != nil, err
		}
		switch child.id {
		case idTrackNumber:
			entry.number = unsignedValue(payload)
		case idCodecID:
			entry.codecID = string(payload)
		case idCodecData:
			entry.private = payload
		}
		return true, nil
	})
	if err != nil {
		return err
	}
	if entry.codecID != opusCodecID || parser.found {
		return nil
	}
	parser.found = true
	parser.audio = opusTrack{number: entry.number, head: entry.private}
	return parser.sink.track(parser.audio)
}

// payloadOf reads the payload of element when its ID is one of wanted. It
// returns nil for any other element, which the caller leaves to be skipped.
func (parser *webmParser) payloadOf(element webmElement, wanted ...uint32) ([]byte, error) {
	for _, id := range wanted {
		if element.id == id {
			return parser.readPayload(element.size)
		}
	}
	return nil, nil
}

func (parser *webmParser) visitCluster(element webmElement) (bool, error) {
	switch element.id {
	case idSimpleBlock:
		return true, parser.readBlock(element.size)
	case idBlockGroup:
		return true, parser.walk(parser.endOf(element), parser.visitBlockGroup)
	}
	return false, nil
}

func (parser *webmParser) visitBlockGroup(element webmElement) (bool, error) {
	if element.id != idBlock {
		return false, nil
	}
	return true, parser.readBlock(element.size)
}

// readBlock reads a block and passes its frame on when it belongs to the Opus
// track. Laced blocks (several frames in one) never occur in YouTube's files.
func (parser *webmParser) readBlock(size int64) error {
	payload, err := parser.readPayload(size)
	if err != nil {
		return err
	}
	number, width := readVint(payload)
	headerLength := width + 3
	if width == 0 || len(payload) < headerLength {
		return fmt.Errorf("%w: broken block", ErrUnsupported)
	}
	if number != parser.audio.number {
		return nil
	}
	if payload[width+2]&0x06 != 0 {
		return fmt.Errorf("%w: laced block", ErrUnsupported)
	}
	return parser.sink.packet(payload[headerLength:])
}

func (parser *webmParser) endOf(element webmElement) int64 {
	if element.size < 0 {
		return -1
	}
	return parser.offset + element.size
}

func (parser *webmParser) readElement() (webmElement, error) {
	id, err := parser.readID()
	if err != nil {
		return webmElement{}, err
	}
	size, err := parser.readSize()
	if err != nil {
		return webmElement{}, err
	}
	return webmElement{id: id, size: size}, nil
}

func (parser *webmParser) readID() (uint32, error) {
	first, err := parser.reader.ReadByte()
	if err != nil {
		return 0, err //nolint:wrapcheck // io.EOF at an element boundary ends the walk.
	}
	parser.offset++
	width := bits.LeadingZeros8(first) + 1
	if width > 4 {
		return 0, fmt.Errorf("%w: bad element ID", ErrUnsupported)
	}
	id := uint32(first)
	for range width - 1 {
		next, err := parser.reader.ReadByte()
		if err != nil {
			return 0, errTruncated
		}
		parser.offset++
		id = id<<8 | uint32(next)
	}
	return id, nil
}

// readSize reads a size, which is -1 for the reserved "unknown" value.
func (parser *webmParser) readSize() (int64, error) {
	first, err := parser.reader.ReadByte()
	if err != nil {
		return 0, errTruncated
	}
	parser.offset++
	width := bits.LeadingZeros8(first) + 1
	if width > 8 {
		return 0, fmt.Errorf("%w: bad element size", ErrUnsupported)
	}
	value := uint64(first) & (0xFF >> width)
	allOnes := value == uint64(0xFF>>width)
	for range width - 1 {
		next, err := parser.reader.ReadByte()
		if err != nil {
			return 0, errTruncated
		}
		parser.offset++
		value = value<<8 | uint64(next)
		allOnes = allOnes && next == 0xFF
	}
	if allOnes {
		return -1, nil
	}
	return int64(value), nil
}

func (parser *webmParser) readPayload(size int64) ([]byte, error) {
	if size < 0 || size > maxPayload {
		return nil, fmt.Errorf("%w: element of %d bytes", ErrUnsupported, size)
	}
	payload := make([]byte, size)
	_, err := io.ReadFull(parser.reader, payload)
	if err != nil {
		return nil, errTruncated
	}
	parser.offset += size
	return payload, nil
}

func (parser *webmParser) skip(size int64) error {
	if size < 0 {
		return fmt.Errorf("%w: skipping an element of unknown size", ErrUnsupported)
	}
	skipped, err := io.CopyN(io.Discard, parser.reader, size)
	parser.offset += skipped
	if err != nil {
		return errTruncated
	}
	return nil
}

// readVint reads a variable-length integer with its marker removed and
// returns it with its width in bytes; the width is 0 when data is too short.
func readVint(data []byte) (uint64, int) {
	if len(data) == 0 {
		return 0, 0
	}
	width := bits.LeadingZeros8(data[0]) + 1
	if width > 8 || len(data) < width {
		return 0, 0
	}
	value := uint64(data[0]) & (0xFF >> width)
	for _, next := range data[1:width] {
		value = value<<8 | uint64(next)
	}
	return value, width
}

func unsignedValue(data []byte) uint64 {
	var value uint64
	for _, next := range data {
		value = value<<8 | uint64(next)
	}
	return value
}
