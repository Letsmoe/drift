package audiotag

import (
	"encoding/binary"
	"fmt"
	"io"
)

const (
	oggMaxSegments    = 255
	oggSegmentSize    = 255
	oggHeaderSize     = 27
	oggPacketsPerPage = 50

	oggFlagContinued = 0x01
	oggFlagFirst     = 0x02
	oggFlagLast      = 0x04

	// oggNoGranule marks a page on which no packet ends.
	oggNoGranule = ^uint64(0)
)

// oggCRCTable is the table of Ogg's checksum: CRC-32 with polynomial 0x04c11db7,
// not reflected, which hash/crc32 does not offer.
var oggCRCTable = buildOggCRCTable()

func buildOggCRCTable() [256]uint32 {
	var table [256]uint32
	for index := range table {
		remainder := uint32(index) << 24
		for range 8 {
			if remainder&0x80000000 != 0 {
				remainder = remainder<<1 ^ 0x04c11db7
			} else {
				remainder <<= 1
			}
		}
		table[index] = remainder
	}
	return table
}

func oggChecksum(page []byte) uint32 {
	var checksum uint32
	for _, value := range page {
		checksum = checksum<<8 ^ oggCRCTable[byte(checksum>>24)^value]
	}
	return checksum
}

// oggWriter frames packets into Ogg pages of one logical stream.
type oggWriter struct {
	destination io.Writer
	serial      uint32
	sequence    uint32
	started     bool

	segments    []byte
	data        []byte
	packetCount int
	continued   bool
	granule     uint64
	endsPacket  bool
	err         error
}

func newOggWriter(destination io.Writer, serial uint32) *oggWriter {
	return &oggWriter{destination: destination, serial: serial, granule: oggNoGranule}
}

// writePacket adds one packet. granule is the position after the packet; a
// packet that does not fit the rest of the page starts a new one, and a packet
// larger than a page (a cover in the tags) spans several.
func (writer *oggWriter) writePacket(packet []byte, granule uint64) {
	lacing := packetLacing(len(packet))
	fitsWholePage := len(lacing) <= oggMaxSegments
	overflows := len(writer.segments)+len(lacing) > oggMaxSegments
	startsOwnPage := !fitsWholePage || overflows
	if startsOwnPage || writer.packetCount >= oggPacketsPerPage {
		writer.flush(0)
	}
	writer.appendSegments(lacing, packet)
	writer.packetCount++
	writer.granule = granule
	writer.endsPacket = true
}

// appendSegments puts the packet's segments on the current page and spills the
// rest onto continuation pages.
func (writer *oggWriter) appendSegments(lacing, packet []byte) {
	for len(lacing) > 0 {
		room := oggMaxSegments - len(writer.segments)
		take := min(room, len(lacing))
		dataLength := min(take*oggSegmentSize, len(packet))
		writer.segments = append(writer.segments, lacing[:take]...)
		writer.data = append(writer.data, packet[:dataLength]...)
		lacing = lacing[take:]
		packet = packet[dataLength:]
		if len(lacing) > 0 {
			writer.endsPacket = false
			writer.granule = oggNoGranule
			writer.flush(oggFlagContinued)
		}
	}
}

// packetLacing is the segment table of one packet: full segments, then the
// remainder, which may be zero to end a packet whose size is a multiple of 255.
func packetLacing(length int) []byte {
	lacing := make([]byte, length/oggSegmentSize+1)
	for index := range len(lacing) - 1 {
		lacing[index] = oggSegmentSize
	}
	lacing[len(lacing)-1] = byte(length % oggSegmentSize)
	return lacing
}

// flush writes the current page; nextFlags is what the following page starts as.
func (writer *oggWriter) flush(nextFlags byte) {
	writer.emit(0, nextFlags)
}

func (writer *oggWriter) emit(extraFlags, nextFlags byte) {
	if len(writer.segments) == 0 || writer.err != nil {
		return
	}
	flags := extraFlags
	if writer.continued {
		flags |= oggFlagContinued
	}
	if !writer.started {
		flags |= oggFlagFirst
	}
	granule := writer.granule
	if !writer.endsPacket {
		granule = oggNoGranule
	}
	page := writer.buildPage(flags, granule)
	_, err := writer.destination.Write(page)
	if err != nil {
		writer.err = fmt.Errorf("audiotag: write ogg page: %w", err)
	}
	writer.started = true
	writer.sequence++
	writer.continued = nextFlags&oggFlagContinued != 0
	writer.segments = writer.segments[:0]
	writer.data = writer.data[:0]
	writer.packetCount = 0
	writer.endsPacket = true
}

func (writer *oggWriter) buildPage(flags byte, granule uint64) []byte {
	page := make([]byte, oggHeaderSize, oggHeaderSize+len(writer.segments)+len(writer.data))
	copy(page, "OggS")
	page[5] = flags
	binary.LittleEndian.PutUint64(page[6:], granule)
	binary.LittleEndian.PutUint32(page[14:], writer.serial)
	binary.LittleEndian.PutUint32(page[18:], writer.sequence)
	page[26] = byte(len(writer.segments))
	page = append(page, writer.segments...)
	page = append(page, writer.data...)
	binary.LittleEndian.PutUint32(page[22:], oggChecksum(page))
	return page
}

// finish writes the last page, marked as the end of the stream, and reports
// the first write error.
func (writer *oggWriter) finish() error {
	writer.emit(oggFlagLast, 0)
	return writer.err
}
