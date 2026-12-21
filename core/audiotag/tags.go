// Package audiotag writes the tags other players read into a downloaded song:
// title, artists, album and cover. YouTube's WebM files hold Opus audio, which
// is remuxed into an Ogg Opus file (Vorbis comments, read by nearly every
// player), and its MP4 files get iTunes-style tags in place.
package audiotag

import (
	"bytes"
	"errors"
	"fmt"
	"image"
	"image/jpeg"
	_ "image/png" // Registers the PNG decoder for NewCover.

	_ "golang.org/x/image/webp" // Decodes WebP covers, which are re-encoded as JPEG.
)

// jpegQuality is high enough that re-encoding a WebP cover does not show.
const jpegQuality = 92

// ErrUnsupported is returned for a file the package cannot read or tag. The
// caller keeps the untouched file.
var ErrUnsupported = errors.New("audiotag: unsupported file")

// Tags is what a player shows for a song.
type Tags struct {
	Title   string
	Artists []string
	Album   string
	Cover   *Cover
}

// Cover is a front cover image in a format every tag format can embed.
type Cover struct {
	Data     []byte
	MimeType string
	Width    int
	Height   int
}

// NewCover reads an image and returns it as a cover. JPEG and PNG are kept as
// they are; anything else the image decoders know (WebP) becomes a JPEG.
func NewCover(data []byte) (*Cover, error) {
	decoded, format, err := image.Decode(bytes.NewReader(data))
	if err != nil {
		return nil, fmt.Errorf("audiotag: read cover: %w", err)
	}
	bounds := decoded.Bounds()
	cover := &Cover{Data: data, Width: bounds.Dx(), Height: bounds.Dy()}
	switch format {
	case "jpeg":
		cover.MimeType = "image/jpeg"
		return cover, nil
	case "png":
		cover.MimeType = "image/png"
		return cover, nil
	}
	return reencodeAsJPEG(cover, decoded)
}

func reencodeAsJPEG(cover *Cover, decoded image.Image) (*Cover, error) {
	var encoded bytes.Buffer
	err := jpeg.Encode(&encoded, decoded, &jpeg.Options{Quality: jpegQuality})
	if err != nil {
		return nil, fmt.Errorf("audiotag: encode cover: %w", err)
	}
	cover.Data = encoded.Bytes()
	cover.MimeType = "image/jpeg"
	return cover, nil
}
