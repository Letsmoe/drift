package recommend

import (
	"context"
	"sort"
	"sync"

	"github.com/letsmoe/drift/core/music"
)

// VibeRequest asks for the songs of a vibe mix.
type VibeRequest struct {
	Phrase string
	// Exclude holds the video IDs not to return again: queued and played songs.
	Exclude map[string]bool
	// Anchor is the song that just played, whose radio is read too; nil when
	// the mix starts.
	Anchor *music.Track
	// Limit is how many songs to return at most.
	Limit int
}

// vibePlaylist is a playlist from a search whose title fits the phrase.
type vibePlaylist struct {
	id    string
	score int
}

// vibePlan is one pass of VibeMix: what it asked the catalog for and what came
// back. Each task writes its own slot, so only the failure and the album years
// need the mutex.
type vibePlan struct {
	vibe    Vibe
	request VibeRequest
	profile *Profile

	mutex   sync.Mutex
	failure error
	// years maps an album ID to its release year, read from album pages when
	// the phrase names a decade.
	years map[string]int

	songSearches     [][]music.Track
	playlistSearches []music.SearchResults
	radio            []music.Track
	playlists        []vibePlaylist
	playlistPages    []*music.PlaylistPage
}

// newVibePlan returns a plan with nothing fetched yet.
func newVibePlan(vibe Vibe, request VibeRequest, profile *Profile) *vibePlan {
	return &vibePlan{vibe: vibe, request: request, profile: profile, years: map[string]int{}}
}

// fetch runs the three rounds of catalog calls: the searches (and the anchor's
// radio), then the playlists they found, then the album pages that tell the
// years of the results when a decade is named. At most 5 song searches, 2
// playlist searches, 1 radio, 3 playlists and 12 albums are asked for, 4 at a
// time, and every response is cached.
func (plan *vibePlan) fetch(ctx context.Context, engine *Engine) {
	runLimited(ctx, engine.logger, plan.firstRound(engine.catalog))
	runLimited(ctx, engine.logger, plan.secondRound(engine.catalog))
	runLimited(ctx, engine.logger, plan.thirdRound(engine.catalog))
}

// task wraps a catalog call so its failure is remembered for the caller.
func (plan *vibePlan) task(name string, run func(ctx context.Context) error) fetchTask {
	return fetchTask{name: "vibe:" + name, run: func(ctx context.Context) error {
		err := run(ctx)
		if err != nil {
			plan.noteFailure(err)
		}
		return err
	}}
}

func (plan *vibePlan) noteFailure(err error) {
	plan.mutex.Lock()
	defer plan.mutex.Unlock()
	if plan.failure == nil {
		plan.failure = err
	}
}

func (plan *vibePlan) rememberYear(albumIdentifier string, year int) {
	plan.mutex.Lock()
	defer plan.mutex.Unlock()
	plan.years[albumIdentifier] = year
}

func (plan *vibePlan) yearOf(albumIdentifier string) int {
	plan.mutex.Lock()
	defer plan.mutex.Unlock()
	return plan.years[albumIdentifier]
}

// firstRound reads the song searches, the playlist searches and the radio of
// the song that just played.
func (plan *vibePlan) firstRound(catalog *cachedCatalog) []fetchTask {
	tasks := []fetchTask{}
	plan.songSearches = make([][]music.Track, len(plan.vibe.Queries))
	for index, query := range plan.vibe.Queries {
		tasks = append(tasks, plan.task("search", func(ctx context.Context) error {
			tracks, err := catalog.searchSongs(ctx, query)
			plan.songSearches[index] = tracks
			return err
		}))
	}
	tasks = append(tasks, plan.playlistSearchTasks(catalog)...)
	if plan.request.Anchor != nil {
		tasks = append(tasks, plan.task("radio", func(ctx context.Context) error {
			tracks, err := catalog.radio(ctx, plan.request.Anchor.VideoID)
			plan.radio = tracks
			return err
		}))
	}
	return tasks
}

// playlistSearchTasks searches playlists for the phrase and the first derived
// query; none when the catalog cannot.
func (plan *vibePlan) playlistSearchTasks(catalog *cachedCatalog) []fetchTask {
	if !catalog.supportsPlaylists() {
		return nil
	}
	queries := plan.vibe.Queries[:min(vibePlaylistSearches, len(plan.vibe.Queries))]
	plan.playlistSearches = make([]music.SearchResults, len(queries))
	tasks := make([]fetchTask, 0, len(queries))
	for index, query := range queries {
		tasks = append(tasks, plan.task("playlist-search", func(ctx context.Context) error {
			results, err := catalog.search(ctx, query)
			plan.playlistSearches[index] = results
			return err
		}))
	}
	return tasks
}

// secondRound reads the first page of the playlists whose titles fit.
func (plan *vibePlan) secondRound(catalog *cachedCatalog) []fetchTask {
	plan.playlists = plan.choosePlaylists()
	plan.playlistPages = make([]*music.PlaylistPage, len(plan.playlists))
	tasks := make([]fetchTask, 0, len(plan.playlists))
	for index, playlist := range plan.playlists {
		tasks = append(tasks, plan.task("playlist", func(ctx context.Context) error {
			page, err := catalog.playlist(ctx, playlist.id)
			if err == nil {
				plan.playlistPages[index] = &page
			}
			return err
		}))
	}
	return tasks
}

// thirdRound reads the album pages of results whose year is unknown, only
// when the phrase names a decade.
func (plan *vibePlan) thirdRound(catalog *cachedCatalog) []fetchTask {
	if plan.vibe.Decade == 0 {
		return nil
	}
	tasks := []fetchTask{}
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

// albumsToLookUp lists the albums of the candidates, in search order, at most
// vibeLookupAlbums.
func (plan *vibePlan) albumsToLookUp() []string {
	albums := []string{}
	seen := map[string]bool{}
	for _, track := range plan.discoveredTracks() {
		albumIdentifier := albumID(track)
		if albumIdentifier == "" || seen[albumIdentifier] || plan.profile.excludes(track) {
			continue
		}
		seen[albumIdentifier] = true
		albums = append(albums, albumIdentifier)
	}
	return albums[:min(vibeLookupAlbums, len(albums))]
}

// discoveredTracks lists the tracks the searches, radio and playlists found,
// in the order the sources are trusted.
func (plan *vibePlan) discoveredTracks() []music.Track {
	tracks := []music.Track{}
	for _, found := range plan.songSearches {
		tracks = append(tracks, firstTracks(found, vibeTracksPerSearch)...)
	}
	for _, page := range plan.playlistPages {
		if page != nil {
			tracks = append(tracks, firstTracks(page.Tracks, vibeTracksPerPlaylist)...)
		}
	}
	return append(tracks, plan.radio...)
}

// choosePlaylists picks the playlists of the searches whose titles share the
// most content words with the vibe, at most vibeMinedPlaylists, best first.
func (plan *vibePlan) choosePlaylists() []vibePlaylist {
	matching := newWordMatcher(plan.vibe)
	found := []vibePlaylist{}
	seen := map[string]bool{}
	for _, results := range plan.playlistSearches {
		for _, shelf := range results.Shelves {
			found = append(found, matchingPlaylists(shelf, matching, seen)...)
		}
	}
	sort.SliceStable(found, func(left, right int) bool { return found[left].score > found[right].score })
	return found[:min(vibeMinedPlaylists, len(found))]
}

// matchingPlaylists lists the shelf's playlists with a title that fits, not
// seen before.
func matchingPlaylists(shelf music.Shelf, matching wordMatcher, seen map[string]bool) []vibePlaylist {
	playlists := []vibePlaylist{}
	for _, item := range shelf.Items {
		if item.Kind != music.ItemKindPlaylist || item.ID == "" || seen[item.ID] {
			continue
		}
		score := matching.count(item.Title)
		if score == 0 {
			continue
		}
		seen[item.ID] = true
		playlists = append(playlists, vibePlaylist{id: item.ID, score: score})
	}
	return playlists
}

// wordMatcher counts how many distinct words of a text are words of the vibe.
type wordMatcher struct {
	words map[string]bool
}

// newWordMatcher collects the content words of the vibe: its cue words, its
// phrase words and its decade.
func newWordMatcher(vibe Vibe) wordMatcher {
	words := wordSet(vibe.Cues...)
	for _, word := range wordsOf(vibe.Phrase) {
		if !vibeStopWords[word] {
			words[word] = true
		}
	}
	return wordMatcher{words: words}
}

// count is how many different words of text the vibe knows.
func (matcher wordMatcher) count(text string) int {
	counted := map[string]bool{}
	for _, word := range wordsOf(text) {
		if matcher.words[word] {
			counted[word] = true
		}
	}
	return len(counted)
}
