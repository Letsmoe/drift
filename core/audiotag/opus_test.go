package audiotag

import (
	"bytes"
	"encoding/base64"
	"encoding/binary"
	"errors"
	"math/rand/v2"
	"os"
	"strings"
	"testing"
)

// oggPage is one parsed page of an Ogg file.
type oggPage struct {
	flags    byte
	granule  uint64
	sequence uint32
	segments []byte
	payload  []byte
	checksum uint32
	expected uint32
}

func readOggPages(t *testing.T, data []byte) []oggPage {
	t.Helper()
	var pages []oggPage
	for len(data) > 0 {
		if len(data) < oggHeaderSize || string(data[:4]) != "OggS" {
			t.Fatalf("no page at %d bytes before the end", len(data))
		}
		segmentCount := int(data[26])
		segments := data[oggHeaderSize : oggHeaderSize+segmentCount]
		payloadLength := 0
		for _, length := range segments {
			payloadLength += int(length)
		}
		pageLength := oggHeaderSize + segmentCount + payloadLength
		raw := bytes.Clone(data[:pageLength])
		checksum := binary.LittleEndian.Uint32(raw[22:])
		binary.LittleEndian.PutUint32(raw[22:], 0)
		pages = append(pages, oggPage{
			flags:    data[5],
			granule:  binary.LittleEndian.Uint64(data[6:]),
			sequence: binary.LittleEndian.Uint32(data[18:]),
			segments: segments,
			payload:  data[oggHeaderSize+segmentCount : pageLength],
			checksum: checksum,
			expected: oggChecksum(raw),
		})
		data = data[pageLength:]
	}
	return pages
}

// oggPackets joins the segments of the pages back into packets.
func oggPackets(pages []oggPage) [][]byte {
	var packets [][]byte
	var current []byte
	for _, page := range pages {
		payload := page.payload
		for _, length := range page.segments {
			current = append(current, payload[:length]...)
			payload = payload[length:]
			if length < oggSegmentSize {
				packets = append(packets, current)
				current = nil
			}
		}
	}
	return packets
}

type packetCollector struct {
	head    []byte
	packets [][]byte
}

func (collector *packetCollector) track(track opusTrack) error {
	collector.head = track.head
	return nil
}

func (collector *packetCollector) packet(data []byte) error {
	collector.packets = append(collector.packets, bytes.Clone(data))
	return nil
}

func readFixture(t *testing.T, name string) []byte {
	t.Helper()
	data, err := os.ReadFile("testdata/" + name)
	if err != nil {
		t.Fatal(err)
	}
	return data
}

func TestOggChecksumMatchesPagesWrittenByFFmpeg(t *testing.T) {
	pages := readOggPages(t, readFixture(t, "reference.opus"))
	if len(pages) < 3 {
		t.Fatalf("reference has %d pages", len(pages))
	}
	for index, page := range pages {
		if page.checksum != page.expected {
			t.Errorf("page %d: ffmpeg wrote checksum %08x, we compute %08x", index, page.checksum, page.expected)
		}
	}
}

func remuxFixture(t *testing.T, tags Tags) ([]byte, *packetCollector) {
	t.Helper()
	source := readFixture(t, "sample.webm")
	var output bytes.Buffer
	err := WebMToOpus(&output, bytes.NewReader(source), tags)
	if err != nil {
		t.Fatal(err)
	}
	original := &packetCollector{}
	err = parseWebMOpus(bytes.NewReader(source), original)
	if err != nil {
		t.Fatal(err)
	}
	return output.Bytes(), original
}

func TestWebMToOpusCopiesPacketsIntoValidPages(t *testing.T) {
	output, original := remuxFixture(t, Tags{Title: "Ray Of Sun"})
	pages := readOggPages(t, output)

	for index, page := range pages {
		if page.checksum != page.expected {
			t.Errorf("page %d has checksum %08x, want %08x", index, page.checksum, page.expected)
		}
		if page.sequence != uint32(index) {
			t.Errorf("page %d has sequence %d", index, page.sequence)
		}
	}
	if pages[0].flags&oggFlagFirst == 0 || pages[len(pages)-1].flags&oggFlagLast == 0 {
		t.Errorf("first and last flags: %02x, %02x", pages[0].flags, pages[len(pages)-1].flags)
	}
	packets := oggPackets(pages)
	if !bytes.Equal(packets[0], original.head) {
		t.Errorf("first packet is not the OpusHead of the WebM file")
	}
	audio := packets[2:]
	if len(audio) != len(original.packets) {
		t.Fatalf("%d audio packets, want %d", len(audio), len(original.packets))
	}
	for index := range audio {
		if !bytes.Equal(audio[index], original.packets[index]) {
			t.Fatalf("packet %d differs from the WebM source", index)
		}
	}
}

func TestWebMToOpusEndsAtTheLengthOfTheAudio(t *testing.T) {
	output, original := remuxFixture(t, Tags{})
	pages := readOggPages(t, output)

	var samples uint64
	for _, packet := range original.packets {
		length, err := opusPacketSamples(packet)
		if err != nil {
			t.Fatal(err)
		}
		samples += length
	}
	preSkip := uint64(binary.LittleEndian.Uint16(original.head[opusPreSkipStart:]))
	if got := pages[len(pages)-1].granule; got != preSkip+samples {
		t.Errorf("final granule = %d, want %d (pre-skip %d plus %d samples)", got, preSkip+samples, preSkip, samples)
	}
	if samples < 70000 || samples > 74000 {
		t.Errorf("1.5 s of audio counted as %d samples at 48 kHz", samples)
	}
}

func commentsOf(t *testing.T, packet []byte) map[string][]string {
	t.Helper()
	if !bytes.HasPrefix(packet, []byte(opusTagsMagic)) {
		t.Fatalf("second packet is %q, not OpusTags", packet[:8])
	}
	rest := packet[8:]
	vendorLength := binary.LittleEndian.Uint32(rest)
	rest = rest[4+vendorLength:]
	count := binary.LittleEndian.Uint32(rest)
	rest = rest[4:]
	comments := map[string][]string{}
	for range count {
		length := binary.LittleEndian.Uint32(rest)
		key, value, _ := strings.Cut(string(rest[4:4+length]), "=")
		comments[key] = append(comments[key], value)
		rest = rest[4+length:]
	}
	return comments
}

func TestWebMToOpusWritesVorbisComments(t *testing.T) {
	cover, err := NewCover(readFixture(t, "cover.jpg"))
	if err != nil {
		t.Fatal(err)
	}
	tags := Tags{Title: "Ray Of Sun", Artists: []string{"Sub Focus", "Dimension"}, Album: "Portals", Cover: cover}
	output, _ := remuxFixture(t, tags)

	comments := commentsOf(t, oggPackets(readOggPages(t, output))[1])

	if comments["TITLE"][0] != "Ray Of Sun" || comments["ALBUM"][0] != "Portals" {
		t.Errorf("title and album = %v, %v", comments["TITLE"], comments["ALBUM"])
	}
	if len(comments["ARTIST"]) != 1 || comments["ARTIST"][0] != "Sub Focus, Dimension" {
		t.Errorf("artists = %v, want one field with every artist", comments["ARTIST"])
	}
	if comments["ALBUMARTIST"][0] != "Sub Focus" {
		t.Errorf("album artist = %v, want the first artist", comments["ALBUMARTIST"])
	}
	block, err := base64.StdEncoding.DecodeString(comments["METADATA_BLOCK_PICTURE"][0])
	if err != nil || !bytes.HasSuffix(block, cover.Data) {
		t.Errorf("picture block does not end with the cover (err %v)", err)
	}
	if binary.BigEndian.Uint32(block) != pictureTypeFront {
		t.Errorf("picture type = %d, want the front cover", binary.BigEndian.Uint32(block))
	}
}

func TestWebMToOpusSpreadsALargeCoverOverSeveralPages(t *testing.T) {
	random := rand.New(rand.NewPCG(1, 2))
	data := make([]byte, 300_000)
	for index := range data {
		data[index] = byte(random.UintN(256))
	}
	cover := &Cover{Data: data, MimeType: "image/jpeg", Width: 600, Height: 600}
	output, original := remuxFixture(t, Tags{Title: "Long", Cover: cover})
	pages := readOggPages(t, output)

	continued := 0
	for index, page := range pages {
		if page.checksum != page.expected {
			t.Errorf("page %d: bad checksum", index)
		}
		if page.flags&oggFlagContinued != 0 {
			continued++
		}
	}
	if continued < 3 {
		t.Errorf("only %d continued pages for a 300 kB cover", continued)
	}
	packets := oggPackets(pages)
	comments := commentsOf(t, packets[1])
	if len(comments["METADATA_BLOCK_PICTURE"]) != 1 {
		t.Fatalf("picture comment missing after paging")
	}
	if len(packets)-2 != len(original.packets) {
		t.Errorf("%d audio packets after the tags, want %d", len(packets)-2, len(original.packets))
	}
}

func TestWebMToOpusRejectsFilesThatAreNotWebM(t *testing.T) {
	for name, content := range map[string][]byte{
		"empty":      {},
		"mp4":        readFixture(t, "sample_fragmented.m4a"),
		"cut in two": readFixture(t, "sample.webm")[:3000],
	} {
		err := WebMToOpus(&bytes.Buffer{}, bytes.NewReader(content), Tags{})
		if err == nil {
			t.Errorf("%s: no error", name)
		}
	}
	err := WebMToOpus(&bytes.Buffer{}, bytes.NewReader([]byte("not a file at all")), Tags{})
	if !errors.Is(err, ErrUnsupported) {
		t.Errorf("garbage gave %v, want ErrUnsupported", err)
	}
}
