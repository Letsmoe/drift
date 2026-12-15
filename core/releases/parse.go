package releases

import (
	"regexp"
	"strconv"
	"strings"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
)

var yearPattern = regexp.MustCompile(`\b(?:19|20)\d{2}\b`)

// parseYear reads the release year out of a card subtitle such as "2024" or
// "Single • 2024"; 0 when there is none.
func parseYear(subtitle string) int {
	text := yearPattern.FindString(subtitle)
	if text == "" {
		return 0
	}
	year, err := strconv.Atoi(text)
	if err != nil {
		return 0
	}
	return year
}

// shelfReleaseKind says what a shelf of an artist page holds: albums, singles
// ("Singles & EPs") or something else, for which it returns false.
func shelfReleaseKind(title string) (string, bool) {
	lowered := strings.ToLower(title)
	if strings.Contains(lowered, "single") {
		return library.ReleaseSingle, true
	}
	if strings.Contains(lowered, "album") {
		return library.ReleaseAlbum, true
	}
	return "", false
}

// releasesOf reads the albums and singles shelves of an artist page. The page
// carries the year but no exact date.
func releasesOf(page music.ArtistPage, artistID, fallbackName string) []library.Release {
	artistName := page.Name
	if artistName == "" {
		artistName = fallbackName
	}
	found := []library.Release{}
	for _, shelf := range page.Shelves {
		kind, wanted := shelfReleaseKind(shelf.Title)
		if !wanted {
			continue
		}
		found = append(found, shelfReleases(shelf, kind, artistID, artistName)...)
	}
	return found
}

func shelfReleases(shelf music.Shelf, kind, artistID, artistName string) []library.Release {
	found := []library.Release{}
	for _, item := range shelf.Items {
		if item.Kind != music.ItemKindAlbum || item.ID == "" {
			continue
		}
		found = append(found, library.Release{
			ID:         item.ID,
			Kind:       kind,
			Title:      item.Title,
			ArtistID:   artistID,
			ArtistName: artistName,
			Year:       parseYear(item.Subtitle),
			Thumbnails: item.Thumbnails,
		})
	}
	return found
}
