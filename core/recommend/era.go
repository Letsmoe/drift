package recommend

import (
	"context"
	"errors"
	"fmt"
	"regexp"
	"sort"
	"strconv"

	"github.com/letsmoe/drift/core/music"
)

var (
	// ErrEraEmpty is returned when no song of the decade could be found.
	ErrEraEmpty = errors.New("recommend: no songs of that decade found")
	// ErrEraRadio is returned for a radio without a usable seed or decade.
	ErrEraRadio = errors.New("recommend: an era radio needs an artist or a genre and a decade")
)

// EraSeedKind says what an era radio starts from.
type EraSeedKind string

// Era seed kinds.
const (
	// EraSeedArtist is an artist, identified by browse ID.
	EraSeedArtist EraSeedKind = "artist"
	// EraSeedGenre is a genre or mood in words ("rock", "soul"); the name is
	// its identity.
	EraSeedGenre EraSeedKind = "genre"
)

// EraSeed is what an era radio starts from.
type EraSeed struct {
	Kind EraSeedKind `json:"kind"`
	// ID is the artist's browse ID; empty for a genre.
	ID   string `json:"id"`
	Name string `json:"name"`
}

// EraRadio is a radio limited to one decade: a plain value that callers keep
// and pass back in, like a Hole.
type EraRadio struct {
	Seed EraSeed `json:"seed"`
	// Decade is the first year of the decade, e.g. 1980.
	Decade int `json:"decade"`
}

// EraRequest asks for songs of an era radio.
type EraRequest struct {
	Radio EraRadio
	// Exclude holds the video IDs not to return again: queued and played songs.
	Exclude map[string]bool
	// Anchor is the song that just played, whose radio is read too; nil when
	// the radio starts.
	Anchor *music.Track
	// Limit is how many songs to return at most.
	Limit int
}

// EraDecadeOf returns the decade a year belongs to: 1987 gives 1980.
func EraDecadeOf(year int) int {
	return year / 10 * 10
}

// EraLabel names a decade the way people say it: "80s", "2000s".
func EraLabel(decade int) string {
	if decade >= 2000 {
		return fmt.Sprintf("%ds", decade)
	}
	return fmt.Sprintf("%02ds", decade%100)
}

// eraReason explains a song by the era radio it plays in.
func eraReason(radio EraRadio) Reason {
	return Reason{Kind: ReasonEra, EntityID: radio.Seed.ID, EntityName: radio.Seed.Name, Text: "Era radio · " + EraLabel(radio.Decade)}
}

// validate reports whether the radio has a seed and a decade.
func (radio EraRadio) validate() error {
	if radio.Decade < 1900 || radio.Decade > 2090 || radio.Decade%10 != 0 {
		return ErrEraRadio
	}
	if radio.Seed.Kind == EraSeedArtist && radio.Seed.ID != "" {
		return nil
	}
	if radio.Seed.Kind == EraSeedGenre && radio.Seed.Name != "" {
		return nil
	}
	return ErrEraRadio
}

var yearPattern = regexp.MustCompile(`\b(?:19|20)\d{2}\b`)

// yearOfText reads a four-digit year out of text such as "2024" or
// "Single • 2024"; 0 when there is none.
func yearOfText(text string) int {
	found := yearPattern.FindString(text)
	if found == "" {
		return 0
	}
	year, err := strconv.Atoi(found)
	if err != nil {
		return 0
	}
	return year
}

// EraDecades lists the decades the artist released an album, single or EP in,
// oldest first, read from the years on their artist page.
func (e *Engine) EraDecades(ctx context.Context, artistID string) ([]int, error) {
	page, err := e.catalog.artist(ctx, artistID)
	if err != nil {
		return nil, err
	}
	return decadesOf(page), nil
}

// decadesOf lists the decades of the page's album years, oldest first.
func decadesOf(page music.ArtistPage) []int {
	found := map[int]bool{}
	for _, album := range albumsOf(page) {
		year := yearOfText(album.Subtitle)
		if year > 0 {
			found[EraDecadeOf(year)] = true
		}
	}
	decades := make([]int, 0, len(found))
	for decade := range found {
		decades = append(decades, decade)
	}
	sort.Ints(decades)
	return decades
}

// EraTracks returns songs released in the radio's decade: albums of the seed
// artist and of related artists from that decade, the radios of the seed's
// top songs and of the song that just played, and searches for the decade,
// each result checked against its album's year. Songs without a known album
// year are left out. Disliked, hidden and blocked songs and the excluded ones
// never appear. Catalog calls are bounded (see the era constants) and cached.
func (e *Engine) EraTracks(ctx context.Context, request EraRequest) ([]music.Track, error) {
	err := request.Radio.validate()
	if err != nil {
		return nil, err
	}
	profile, _, err := e.profileAt(ctx, e.now())
	if err != nil {
		return nil, err
	}
	steering, err := e.Steering(ctx)
	if err != nil {
		return nil, err
	}
	plan := newEraPlan(request, profile)
	plan.fetch(ctx, e)
	scored := scoreExtension(plan.candidates(), profile, steering, request.Exclude)
	tracks := diversifyEra(scored, request.Radio.Seed, request.Limit)
	if len(tracks) > 0 {
		return tracks, nil
	}
	if plan.failure != nil {
		return nil, plan.failure
	}
	return nil, ErrEraEmpty
}
