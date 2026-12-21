package download

import (
	"strings"
	"unicode"
	"unicode/utf8"

	"github.com/letsmoe/drift/core/music"
)

const (
	// maxNameBytes keeps a name well below the 255 bytes a file name may have,
	// leaving room for an extension and the " (1)" a duplicate gets.
	maxNameBytes = 120

	unknownArtist = "Unknown Artist"
	unknownTitle  = "Untitled"
)

// publicRelativePath is where a song goes inside the shared folder:
// Artist/Album/Title.ext, or Artist/Title.ext for a song without an album.
// The platform puts its own folder in front and picks another name when this
// one is taken, so two songs that share all three names are both kept.
func publicRelativePath(track music.Track, extension string) string {
	parts := []string{cleanName(firstArtistName(track), unknownArtist)}
	album := albumFolder(track)
	if album != "" {
		parts = append(parts, album)
	}
	parts = append(parts, cleanName(track.Title, unknownTitle)+extension)
	return strings.Join(parts, "/")
}

// albumFolder is empty for a song without an album, which then sits directly
// under its artist.
func albumFolder(track music.Track) string {
	if track.Album == nil {
		return ""
	}
	return cleanName(track.Album.Name, "")
}

func firstArtistName(track music.Track) string {
	for _, artist := range track.Artists {
		if strings.TrimSpace(artist.Name) != "" {
			return artist.Name
		}
	}
	return ""
}

// cleanName turns text into one path segment every file system accepts.
func cleanName(text, fallback string) string {
	cleaned := strings.Map(replaceUnsafe, text)
	cleaned = strings.Join(strings.Fields(cleaned), " ")
	cleaned = truncateName(cleaned)
	cleaned = strings.Trim(cleaned, " .")
	if cleaned == "" {
		return fallback
	}
	return cleaned
}

// replaceUnsafe swaps the characters that FAT, exFAT and Android's media
// store refuse in a name, and control characters, for an underscore.
func replaceUnsafe(character rune) rune {
	if unicode.IsControl(character) || strings.ContainsRune(`/\:*?"<>|`, character) {
		return '_'
	}
	return character
}

func truncateName(name string) string {
	if len(name) <= maxNameBytes {
		return name
	}
	cut := maxNameBytes
	for cut > 0 && !utf8.RuneStart(name[cut]) {
		cut--
	}
	return name[:cut]
}
