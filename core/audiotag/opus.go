package audiotag

import (
	"bytes"
	"encoding/base64"
	"encoding/binary"
	"fmt"
	"io"
	"strings"
)

const (
	opusVendor       = "Drift"
	opusHeadMinimum  = 19
	opusHeadMagic    = "OpusHead"
	opusTagsMagic    = "OpusTags"
	opusPreSkipStart = 10
	oggSerial        = 0x44524654
	// pictureTypeFront is the FLAC picture type of a front cover.
	pictureTypeFront = 3
	pictureDepth     = 24
)

// WebMToOpus remuxes the Opus audio of a WebM file into an Ogg Opus file with
// Vorbis comments for tags. The audio packets are copied as they are, so
// nothing is decoded or re-encoded. A file that is not WebM with Opus audio
// fails with ErrUnsupported.
func WebMToOpus(destination io.Writer, source io.Reader, tags Tags) error {
	remuxer := &opusRemuxer{writer: newOggWriter(destination, oggSerial), tags: tags}
	err := parseWebMOpus(source, remuxer)
	if err != nil {
		return err
	}
	if !remuxer.wroteHeaders {
		return fmt.Errorf("%w: no audio", ErrUnsupported)
	}
	return remuxer.writer.finish()
}

// opusRemuxer turns the packets of a WebM file into Ogg pages.
type opusRemuxer struct {
	writer       *oggWriter
	tags         Tags
	wroteHeaders bool
	preSkip      uint64
	position     uint64
}

func (remuxer *opusRemuxer) track(track opusTrack) error {
	if len(track.head) < opusHeadMinimum || !bytes.HasPrefix(track.head, []byte(opusHeadMagic)) {
		return fmt.Errorf("%w: no OpusHead", ErrUnsupported)
	}
	remuxer.preSkip = uint64(binary.LittleEndian.Uint16(track.head[opusPreSkipStart:]))
	remuxer.position = remuxer.preSkip
	remuxer.writer.writePacket(track.head, 0)
	remuxer.writer.flush(0)
	remuxer.writer.writePacket(opusTagsPacket(remuxer.tags), 0)
	remuxer.writer.flush(0)
	remuxer.wroteHeaders = true
	return remuxer.writer.err
}

func (remuxer *opusRemuxer) packet(data []byte) error {
	samples, err := opusPacketSamples(data)
	if err != nil {
		return err
	}
	remuxer.position += samples
	remuxer.writer.writePacket(data, remuxer.position)
	return remuxer.writer.err
}

// opusPacketSamples is the length of a packet in samples at 48 kHz, read from
// its table-of-contents byte (RFC 6716, section 3.1).
func opusPacketSamples(packet []byte) (uint64, error) {
	if len(packet) == 0 {
		return 0, fmt.Errorf("%w: empty Opus packet", ErrUnsupported)
	}
	frames, err := opusFrameCount(packet)
	if err != nil {
		return 0, err
	}
	return frames * opusFrameSamples(packet[0]>>3), nil
}

func opusFrameCount(packet []byte) (uint64, error) {
	switch packet[0] & 0x03 {
	case 0:
		return 1, nil
	case 1, 2:
		return 2, nil
	}
	if len(packet) < 2 {
		return 0, fmt.Errorf("%w: short Opus packet", ErrUnsupported)
	}
	return uint64(packet[1] & 0x3F), nil
}

// opusFrameSamples is the length of one frame for a TOC configuration number.
func opusFrameSamples(config byte) uint64 {
	silkOrCelt := [4]uint64{480, 960, 1920, 2880}
	hybrid := [2]uint64{480, 960}
	celt := [4]uint64{120, 240, 480, 960}
	switch {
	case config < 12:
		return silkOrCelt[config%4]
	case config < 16:
		return hybrid[config%2]
	}
	return celt[config%4]
}

// opusTagsPacket is the OpusTags header: the Vorbis comments of the tags.
func opusTagsPacket(tags Tags) []byte {
	comments := vorbisComments(tags)
	var packet bytes.Buffer
	packet.WriteString(opusTagsMagic)
	writeLittleEndianString(&packet, opusVendor)
	_ = binary.Write(&packet, binary.LittleEndian, uint32(len(comments)))
	for _, comment := range comments {
		writeLittleEndianString(&packet, comment)
	}
	return packet.Bytes()
}

func writeLittleEndianString(destination *bytes.Buffer, text string) {
	_ = binary.Write(destination, binary.LittleEndian, uint32(len(text)))
	destination.WriteString(text)
}

func vorbisComments(tags Tags) []string {
	var comments []string
	if tags.Title != "" {
		comments = append(comments, "TITLE="+tags.Title)
	}
	if len(tags.Artists) > 0 {
		// One field with every artist: Android's media store keeps only the last of several.
		comments = append(comments, "ARTIST="+strings.Join(tags.Artists, ", "))
	}
	if len(tags.Artists) > 0 {
		comments = append(comments, "ALBUMARTIST="+tags.Artists[0])
	}
	if tags.Album != "" {
		comments = append(comments, "ALBUM="+tags.Album)
	}
	if tags.Cover != nil {
		picture := base64.StdEncoding.EncodeToString(flacPicture(tags.Cover))
		comments = append(comments, "METADATA_BLOCK_PICTURE="+picture)
	}
	return comments
}

// flacPicture is the METADATA_BLOCK_PICTURE structure of the FLAC format,
// which Ogg Vorbis and Opus use for embedded covers.
func flacPicture(cover *Cover) []byte {
	var block bytes.Buffer
	writeBigEndian := func(value int) {
		_ = binary.Write(&block, binary.BigEndian, uint32(value))
	}
	writeBigEndian(pictureTypeFront)
	writeBigEndian(len(cover.MimeType))
	block.WriteString(cover.MimeType)
	writeBigEndian(0)
	writeBigEndian(cover.Width)
	writeBigEndian(cover.Height)
	writeBigEndian(pictureDepth)
	writeBigEndian(0)
	writeBigEndian(len(cover.Data))
	block.Write(cover.Data)
	return block.Bytes()
}
