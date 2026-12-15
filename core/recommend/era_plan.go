package recommend

import (
	"context"
	"fmt"
	"sync"

	"github.com/letsmoe/drift/core/music"
)

// eraAlbum is an album of the decade chosen to be mined for songs.
type eraAlbum struct {
	id     string
	source string
}

// eraPlan is one pass of EraTracks: what it asked the catalog for and what
// came back. Each task writes its own slot, so only the years and the first
// failure need the mutex.
type eraPlan struct {
	request EraRequest
	profile *Profile

	mutex   sync.Mutex
	failure error
	// years maps an album ID to its release year, read from artist pages'
	// album shelves and from album pages.
	years map[string]int

	seedPage     *music.ArtistPage
	relatedPages []*music.ArtistPage
	radios       [][]music.Track
	searches     [][]music.Track
	mined        []eraAlbum
	minedPages   []*music.AlbumPage
}

// newEraPlan returns a plan with nothing fetched yet.
func newEraPlan(request EraRequest, profile *Profile) *eraPlan {
	return &eraPlan{request: request, profile: profile, years: map[string]int{}}
}

// fetch runs the three rounds of catalog calls: the seed's page, searches and
// the anchor's radio; then related artists and the seed's radios; then the
// album pages to mine and to read years from.
func (plan *eraPlan) fetch(ctx context.Context, engine *Engine) {
	runLimited(ctx, engine.logger, plan.firstRound(engine.catalog))
	runLimited(ctx, engine.logger, plan.secondRound(engine.catalog))
	runLimited(ctx, engine.logger, plan.thirdRound(engine.catalog))
}

// task wraps a catalog call so its failure is remembered for the caller.
func (plan *eraPlan) task(name string, run func(ctx context.Context) error) fetchTask {
	return fetchTask{name: "era:" + name, run: func(ctx context.Context) error {
		err := run(ctx)
		if err != nil {
			plan.noteFailure(err)
		}
		return err
	}}
}

func (plan *eraPlan) noteFailure(err error) {
	plan.mutex.Lock()
	defer plan.mutex.Unlock()
	if plan.failure == nil {
		plan.failure = err
	}
}

// rememberYears records the release years of an artist page's albums.
func (plan *eraPlan) rememberYears(page music.ArtistPage) {
	plan.mutex.Lock()
	defer plan.mutex.Unlock()
	for _, album := range albumsOf(page) {
		year := yearOfText(album.Subtitle)
		if year > 0 {
			plan.years[album.ID] = year
		}
	}
}

func (plan *eraPlan) rememberYear(albumIdentifier string, year int) {
	plan.mutex.Lock()
	defer plan.mutex.Unlock()
	plan.years[albumIdentifier] = year
}

func (plan *eraPlan) yearOf(albumIdentifier string) int {
	plan.mutex.Lock()
	defer plan.mutex.Unlock()
	return plan.years[albumIdentifier]
}

// searchQueries are the searches that fall back to the decade's songs.
func (plan *eraPlan) searchQueries() []string {
	radio := plan.request.Radio
	decadeText := fmt.Sprintf("%ds", radio.Decade)
	if radio.Seed.Kind == EraSeedArtist {
		return []string{decadeText + " songs like " + radio.Seed.Name}
	}
	return []string{
		decadeText + " " + radio.Seed.Name,
		"best " + radio.Seed.Name + " songs of the " + decadeText,
		radio.Seed.Name + " hits " + decadeText,
	}
}

// firstRound reads the seed artist's page, the searches and the radio of the
// song that just played.
func (plan *eraPlan) firstRound(catalog *cachedCatalog) []fetchTask {
	tasks := []fetchTask{}
	if plan.request.Radio.Seed.Kind == EraSeedArtist {
		tasks = append(tasks, plan.task("seed", func(ctx context.Context) error {
			page, err := catalog.artist(ctx, plan.request.Radio.Seed.ID)
			if err == nil {
				plan.seedPage = &page
				plan.rememberYears(page)
			}
			return err
		}))
	}
	queries := plan.searchQueries()
	plan.searches = make([][]music.Track, len(queries))
	for index, query := range queries {
		tasks = append(tasks, plan.task("search", func(ctx context.Context) error {
			tracks, err := catalog.searchSongs(ctx, query)
			plan.searches[index] = tracks
			return err
		}))
	}
	if plan.request.Anchor != nil {
		tasks = append(tasks, plan.radioTask(catalog, plan.request.Anchor.VideoID))
	}
	return tasks
}

// radioTask reads one radio into the next free slot of the radios.
func (plan *eraPlan) radioTask(catalog *cachedCatalog, videoID string) fetchTask {
	plan.mutex.Lock()
	slot := len(plan.radios)
	plan.radios = append(plan.radios, nil)
	plan.mutex.Unlock()
	return plan.task("radio", func(ctx context.Context) error {
		tracks, err := catalog.radio(ctx, videoID)
		plan.radios[slot] = tracks
		return err
	})
}

// secondRound reads the pages of related artists and the radios of the seed
// artist's top songs.
func (plan *eraPlan) secondRound(catalog *cachedCatalog) []fetchTask {
	if plan.seedPage == nil {
		return nil
	}
	tasks := []fetchTask{}
	related := plan.relatedArtistsOfSeed()
	plan.relatedPages = make([]*music.ArtistPage, len(related))
	for index, artist := range related {
		tasks = append(tasks, plan.task("related", func(ctx context.Context) error {
			page, err := catalog.artist(ctx, artist.ID)
			if err == nil {
				plan.relatedPages[index] = &page
				plan.rememberYears(page)
			}
			return err
		}))
	}
	for _, song := range plan.radioSeedSongs() {
		tasks = append(tasks, plan.radioTask(catalog, song.VideoID))
	}
	return tasks
}

// relatedArtistsOfSeed lists the first related artists of the seed's page that
// are not the seed and not blocked.
func (plan *eraPlan) relatedArtistsOfSeed() []music.Item {
	related := []music.Item{}
	for _, artist := range relatedArtists(*plan.seedPage) {
		if len(related) == eraRelatedArtists {
			break
		}
		if artist.ID == plan.request.Radio.Seed.ID || plan.profile.BlockedArtists[artist.ID] {
			continue
		}
		related = append(related, artist)
	}
	return related
}

// radioSeedSongs are the seed artist's first top songs the user can be offered.
func (plan *eraPlan) radioSeedSongs() []music.Track {
	songs := []music.Track{}
	for _, song := range plan.seedPage.TopSongs {
		if len(songs) == eraRadioSeeds {
			break
		}
		if song.VideoID != "" && !plan.profile.excludes(song) {
			songs = append(songs, song)
		}
	}
	return songs
}

// thirdRound reads the albums of the decade to mine and the albums whose year
// the radio and search results still lack.
func (plan *eraPlan) thirdRound(catalog *cachedCatalog) []fetchTask {
	plan.mined = plan.chooseMinedAlbums()
	plan.minedPages = make([]*music.AlbumPage, len(plan.mined))
	tasks := []fetchTask{}
	for index, album := range plan.mined {
		tasks = append(tasks, plan.task("album", func(ctx context.Context) error {
			page, err := catalog.album(ctx, album.id)
			if err == nil {
				plan.minedPages[index] = &page
			}
			return err
		}))
	}
	for _, albumIdentifier := range plan.albumsToLookUp() {
		tasks = append(tasks, plan.task("year", func(ctx context.Context) error {
			page, err := catalog.album(ctx, albumIdentifier)
			if err == nil {
				plan.rememberYear(albumIdentifier, yearOfText(page.Year))
			}
			return err
		}))
	}
	return tasks
}

// albumsToLookUp lists the albums of radio and search results with an unknown
// year, radios first, at most eraLookupAlbums.
func (plan *eraPlan) albumsToLookUp() []string {
	albums := []string{}
	seen := map[string]bool{}
	for _, tracks := range append(append([][]music.Track{}, plan.radios...), plan.searches...) {
		for _, track := range tracks {
			albumIdentifier := albumID(track)
			if albumIdentifier == "" || seen[albumIdentifier] || plan.yearOf(albumIdentifier) != 0 || plan.profile.excludes(track) {
				continue
			}
			seen[albumIdentifier] = true
			albums = append(albums, albumIdentifier)
		}
	}
	return albums[:min(eraLookupAlbums, len(albums))]
}

// chooseMinedAlbums picks up to eraMinedAlbums albums of the decade: the seed
// artist's first ones lead, then one of each related artist, then more of the
// seed's.
func (plan *eraPlan) chooseMinedAlbums() []eraAlbum {
	decade := plan.request.Radio.Decade
	seedAlbums := []eraAlbum{}
	if plan.seedPage != nil {
		seedAlbums = albumsInDecade(*plan.seedPage, decade, SourceEraArtist)
	}
	lead := min(eraMinedAlbums/2, len(seedAlbums))
	chosen := append([]eraAlbum{}, seedAlbums[:lead]...)
	for _, page := range plan.relatedPages {
		if page == nil {
			continue
		}
		chosen = append(chosen, firstAlbums(albumsInDecade(*page, decade, SourceEraRelated), 1)...)
	}
	chosen = append(chosen, seedAlbums[lead:]...)
	return chosen[:min(eraMinedAlbums, len(chosen))]
}

// firstAlbums returns the first count albums.
func firstAlbums(albums []eraAlbum, count int) []eraAlbum {
	return albums[:min(count, len(albums))]
}

// albumsInDecade lists the albums of the page released in the decade.
func albumsInDecade(page music.ArtistPage, decade int, source string) []eraAlbum {
	albums := []eraAlbum{}
	for _, album := range albumsOf(page) {
		year := yearOfText(album.Subtitle)
		if year > 0 && EraDecadeOf(year) == decade {
			albums = append(albums, eraAlbum{id: album.ID, source: source})
		}
	}
	return albums
}
