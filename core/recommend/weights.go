package recommend

import "time"

// Every tunable number of the engine lives in this file so the relative
// strengths of signals, sources and penalties can be read side by side.

// Taste profile decay and signal windows.
const (
	// AffinityHalfLife is how fast a signal fades: its weight halves every
	// half-life.
	AffinityHalfLife = 30 * 24 * time.Hour
	// signalWindow bounds how far back signals are read. After six half-lives
	// a signal keeps under 2% of its weight.
	signalWindow = 6 * AffinityHalfLife
	// ignoredImpressionWindow bounds the "shown but not clicked" signal and
	// feed fatigue.
	ignoredImpressionWindow = 30 * 24 * time.Hour
)

// Signal weights per track interaction, strongest positive first. Every play
// row is its own signal, so repeats add up. Negative weights express distaste.
const (
	weightLike              = 3.0
	weightCompletedPlay     = 2.0
	weightPlaylistAdd       = 1.5
	weightPartialPlay       = 1.0
	weightClick             = 0.5
	weightIgnoredImpression = -0.15
	weightEarlySkip         = -1.5
	weightDislike           = -3.0
	// ignoredImpressionCap bounds how many ignored showings of one track count.
	ignoredImpressionCap = 3
)

// Direct feedback on a recommendation ("More of this", "Less like this"). Each
// track holds one verdict with a count of how often it was repeated, and the
// signal is the weight times the count, capped. Both are as strong as a
// completed play: a single "less" cancels one on that track's artist and album,
// while a dislike (−3) is stronger and also excludes the track for good. More
// of this is below a like (3) because it only says "show me such songs", not
// that the song itself is loved.
const (
	weightMoreLikeThis = 2.0
	weightLessLikeThis = -2.0
	// feedbackCountCap bounds how many repeats of one verdict add up.
	feedbackCountCap = 3
	// lessHideWindow is how long a "less like this" keeps that track out of
	// recommendations; a repeated verdict hides it for good.
	lessHideWindow = AffinityHalfLife
	// lessRepeatsToHide is how many "less" in a row hide a track with no time
	// window, like a dislike.
	lessRepeatsToHide = 2
)

// Entities the user saved in the library count as a standing signal, added to
// the raw affinity before it is normalized. A follow is worth a like plus a
// completed play; a saved album is slightly less.
const (
	followedArtistBoost = 5.0
	savedAlbumBoost     = 4.0
)

// Play interpretation.
const (
	// A play that stopped before both thresholds is an early skip.
	earlySkipSeconds  = 30
	earlySkipFraction = 0.5
	// A play that reached this share of the duration counts as completed.
	completedFraction = 0.8
	// skipGrace keeps a play that just started from counting as skipped.
	skipGrace = 5 * time.Minute
)

// Time of day (see daypart.go). Plays are weighed by how close the hour they
// happened at is to the hour of the request, blended with the all-day weight.
const (
	// Daypart boundaries in local hours: morning from 5, day from 11, evening
	// from 17 and night from 22 until 5. A daypart names the mix and keys the
	// memoized feed; the lean itself is the smooth kernel below.
	daypartMorningStart = 5
	daypartDayStart     = 11
	daypartEveningStart = 17
	daypartNightStart   = 22
	// daypartBlend is how much of a play's weight comes from its closeness to
	// the current hour; the rest is the all-day weight.
	daypartBlend = 0.35
	// daypartKernelWidthHours is the standard deviation of the bell curve
	// (wrapped around midnight) that rates how close two hours are.
	daypartKernelWidthHours = 3.0
	// daypartMinimumPlays is how many plays the history needs before it leans
	// at all; fewer say nothing about habits.
	daypartMinimumPlays = 8
	// daypartMaxFactor caps how much one play's weight can grow.
	daypartMaxFactor = 2.5
	// daypartSeedLean is how much stronger a seed must be at this hour than
	// over the whole day to count as a seed of the daypart's mix, and
	// daypartMixMinimumSeeds how many such seeds the mix needs to be offered.
	daypartSeedLean        = 1.25
	daypartMixMinimumSeeds = 2
	// daypartMixSeedLimit is how many of the leaning seeds feed the mix.
	daypartMixSeedLimit = 3
)

// Candidate generation sizes.
const (
	// seedMinimumWeight is the decayed signal weight a track needs to seed
	// radio candidates (a completed play from up to a month ago).
	seedMinimumWeight = 1.0
	seedLimit         = 8
	// radioTracksPerSeed caps each seed's radio list.
	radioTracksPerSeed = 24
	topArtistLimit     = 5
	// tracksPerArtist caps the top songs taken from one artist page.
	tracksPerArtist = 20
	// exploreArtistLimit is the number of unknown related artists explored.
	exploreArtistLimit     = 4
	tracksPerExploreArtist = 10
	recentSearchLimit      = 3
	recentSearchWindow     = 14 * 24 * time.Hour
	tracksPerSearch        = 20
	// rediscoverWindow is how long a loved track must have been unplayed to
	// be offered again.
	rediscoverWindow = 30 * 24 * time.Hour
	rediscoverLimit  = 30
	homeTrackLimit   = 40
)

// Deep cuts: never played tracks from the albums of the strongest artists.
const (
	// deepCutArtistLimit is how many of the top artists are mined, those with
	// at least deepCutMinimumAffinity.
	deepCutArtistLimit     = 6
	deepCutMinimumAffinity = 0.4
	deepCutAlbumsPerArtist = 2
	// deepCutAlbumFetchLimit bounds the album pages one ranking pass fetches;
	// the albums are dealt out one artist at a time, strongest artist first.
	deepCutAlbumFetchLimit = 8
	deepCutTracksPerAlbum  = 4
	deepCutTracksPerArtist = 8
)

// Network access to the catalog.
const (
	// fetchConcurrency is how many catalog requests run at once.
	fetchConcurrency = 4
	// fetchTimeout bounds one catalog request.
	fetchTimeout = 15 * time.Second
	// Cached catalog responses live this long in the library cache.
	radioCacheTTL  = 24 * time.Hour
	artistCacheTTL = 24 * time.Hour
	albumCacheTTL  = 24 * time.Hour
	searchCacheTTL = 24 * time.Hour
	homeCacheTTL   = time.Hour
)

// Source priors: how much a candidate source is trusted before its content is
// scored, in [0, 1]. YouTube Music's radio is collaborative filtering over its
// whole audience, so it ranks highest. SourceArtist is scaled by the artist's
// affinity when candidates are generated.
var sourcePriors = map[string]float64{
	SourceRadio:      1.0,
	SourceArtist:     0.65,
	SourceSearch:     0.4,
	SourceRediscover: 0.35,
	SourceExplore:    0.3,
	SourceYouTube:    0.3,
	// SourceDeepCuts is scaled by the artist's affinity, like SourceArtist.
	SourceDeepCuts: 0.5,
}

// Prior shaping.
const (
	// rankDecay lowers a candidate's prior with its position within its source.
	rankDecay = 0.05
	// seedWeightInfluence is how much a seed's strength scales the prior of
	// its radio tracks (0 = not at all, 1 = fully proportional).
	seedWeightInfluence = 0.5
	// multiSourceBonus is added to the prior per extra source that found the
	// same track.
	multiSourceBonus = 0.1
)

// Ranking: score = affinity + prior − penalties.
const (
	rankWeightAffinity    = 1.0
	rankWeightSourcePrior = 0.6

	// Recently played tracks sink: heavily within a day, lightly within a week.
	penaltyPlayedToday    = 1.0
	penaltyPlayedThisWeek = 0.3
	playedTodayWindow     = 24 * time.Hour
	playedThisWeekWindow  = 7 * 24 * time.Hour
	// Fatigue: each showing without a click beyond the free ones costs this.
	penaltyFatiguePerShow = 0.15
	fatigueFreeShows      = 1
)

// Affinity match: how a track's artist and album affinities mix into one
// [-1, 1] value.
const (
	matchWeightArtist = 0.7
	matchWeightAlbum  = 0.3
)

// Re-ranking.
const (
	// pageSize is the span the diversity caps apply to.
	pageSize            = 24
	maxPerArtistPerPage = 2
	maxPerAlbumPerPage  = 3
	// maxSameSourceRun is how many items from one source may follow each other.
	maxSameSourceRun = 2
	// explorationEvery reserves every seventh slot (~15%) for exploration.
	explorationEvery = 7
)

// Steering (see Steering). Every effect is zero at the neutral setting.
const (
	// steerNoveltyWeight is the score swing of noveltyAlignment at full
	// novelty: +0.6 for a track of unknown artists, -0.6 for a loved artist.
	steerNoveltyWeight = 0.6
	// steerFamiliarSourceShift and steerExploreSourceShift scale the priors of
	// the known-artist sources (artist, rediscover) down and of exploration up
	// by this share per unit of novelty: at +1 artist is 0.4x and explore 1.8x.
	steerFamiliarSourceShift = 0.6
	steerExploreSourceShift  = 0.8
	// steerDeepCutSourceShift raises the deep cuts prior by this share per unit
	// of novelty (never lowers it): unplayed songs are new music, even from a
	// loved artist.
	steerDeepCutSourceShift = 0.4
	// steerExtraTopArtists and steerExtraExploreArtists are how many more
	// artist pages are fetched at the end of the familiar or new side.
	steerExtraTopArtists     = 3
	steerExtraExploreArtists = 4
	// explorationEveryNewest and explorationEveryFamiliar are the slot
	// intervals of reserved exploration at full novelty and full familiarity;
	// explorationEvery is the neutral one.
	explorationEveryNewest   = 3
	explorationEveryFamiliar = 14
	// steerEnergyWeight is the score swing of energyOf at full energy steering:
	// a track with an energetic cue gains it, one with a calm cue loses it.
	steerEnergyWeight = 0.8
	// moodSourceThreshold is how far the energy steering must lean before the
	// mood searches add candidates.
	moodSourceThreshold = 0.3
	// moodPrior is the mood source's prior at full energy steering; it scales
	// with how far the steering leans.
	moodPrior          = 0.5
	tracksPerMoodQuery = 15
)

// Discover (swipe previews, see Discover and RecordDiscoverView).
const (
	// discoverSeenWindow is how long a track that was shown in Discover stays
	// out of it.
	discoverSeenWindow = 30 * 24 * time.Hour
	// discoverCacheTTL is how long later pages (offset > 0) read the queue the
	// first page built.
	discoverCacheTTL = 30 * time.Minute
	// A preview left within discoverSkipSeconds counts as an ignored impression
	// (−0.15, like a shown but unclicked row); one heard for at least
	// discoverListenSeconds as a clicked impression (+0.5); anything between
	// only marks the track as seen.
	discoverSkipSeconds   = 5.0
	discoverListenSeconds = 15.0
)

// Rabbit hole (a chain of related artists, see StartHole).
const (
	// holeCandidatesPerStep is how many related artists a step offers, the
	// chosen one included.
	holeCandidatesPerStep = 4
	// holeTracksPerStep is how many top songs a step carries.
	holeTracksPerStep = 3
	// holeFirstSteps is how many steps a new hole has, the seed artist
	// included; HoleExtensionSteps is how many a queue's autoplay and the
	// screen's scrolling add at a time.
	holeFirstSteps     = 5
	HoleExtensionSteps = 2
	// holeRefillLimit caps how many steps a chosen branch rebuilds at once; the
	// chain extends lazily from there.
	holeRefillLimit = 6
	// holeProbeLimit is how many candidates without a playable song are skipped
	// before a step gives up.
	holeProbeLimit = 6
	// A related artist scores weight * noveltyAlignment minus its position on
	// the shelf times holePositionPenalty, with the weight
	// holeNoveltyBase + holeNoveltySteer * steering.Novelty: unknown artists
	// lead by default, known ones when the steering asks for familiar music.
	holeNoveltyBase     = 0.5
	holeNoveltySteer    = 0.8
	holePositionPenalty = 0.05
)

// Era radio (songs of one decade, see EraTracks).
const (
	// eraStartLimit and eraExtendLimit are how many songs a new era radio and
	// each autoplay extension return.
	eraStartLimit  = 25
	eraExtendLimit = 15
	// eraRelatedArtists is how many related artists' pages are read for albums
	// of the decade; eraRadioSeeds how many of the seed artist's top songs
	// have their radio read.
	eraRelatedArtists = 4
	eraRadioSeeds     = 2
	// eraMinedAlbums caps the album pages read for their tracks, and
	// eraLookupAlbums the album pages read only to learn the year of a radio
	// or search result. Together with the artist pages, radios and searches
	// this bounds one call; every response is cached for a day.
	eraMinedAlbums  = 6
	eraLookupAlbums = 16
	// eraSeedArtistPerCall and eraOtherArtistPerCall cap the songs of one
	// artist in one call (the seed artist may lead), eraAlbumPerCall those of
	// one album.
	eraSeedArtistPerCall  = 6
	eraOtherArtistPerCall = 2
	eraAlbumPerCall       = 3
	// Source priors, before the rank decay and the taste score are added.
	eraPriorSeedArtist = 0.9
	eraPriorRelated    = 0.7
	eraPriorRadio      = 0.8
	eraPriorSearch     = 0.4
)

// Vibe mix (a free-text phrase turned into a mix, see VibeMix).
const (
	// vibeStartLimit and vibeExtendLimit are how many songs a new vibe mix and
	// each autoplay extension return.
	vibeStartLimit  = 40
	vibeExtendLimit = 15
	// vibeMaxPhraseLength cuts longer phrases; vibeMaxQueries bounds the song
	// searches and vibeQueriesPerEntry how many of an entry's searches are used.
	vibeMaxPhraseLength = 80
	vibeMaxQueries      = 5
	vibeQueriesPerEntry = 2
	// vibePlaylistSearches is how many searches look for playlists, and
	// vibeMinedPlaylists how many matching playlists are read for songs.
	vibePlaylistSearches = 2
	vibeMinedPlaylists   = 3
	// vibeTracksPerSearch and vibeTracksPerPlaylist cap what one search or
	// playlist contributes.
	vibeTracksPerSearch   = 20
	vibeTracksPerPlaylist = 25
	// vibeLookupAlbums bounds the album pages read to learn the year of the
	// results when the phrase names a decade.
	vibeLookupAlbums = 12
	// vibeLibraryScan is how many of the user's liked or played songs are
	// checked against the vibe, and vibeLibraryLimit how many may fit.
	vibeLibraryScan  = 300
	vibeLibraryLimit = 15
	// vibeEnergyThreshold is how far the phrase's energy must lean before a
	// song's own energy cue words make it fit the vibe.
	vibeEnergyThreshold = 0.3
	// Source priors, before the rank decay and the taste score are added.
	vibePriorSearch   = 0.7
	vibePriorPlaylist = 0.6
	vibePriorLibrary  = 0.55
	vibePriorRadio    = 0.5
	// Score bonuses: a title, album or artist name with a cue word of the
	// vibe, an artist the user loves (affinity of at least
	// vibeLovedArtistAffinity) and a known album year in the named decade.
	vibeCueBonus            = 0.35
	vibeLovedArtistBonus    = 0.3
	vibeLovedArtistAffinity = 0.4
	vibeDecadeBonus         = 0.4
)

// Output shaping.
const (
	// feedCacheTTL is how long a ranked feed serves later pages (offset > 0),
	// so pagination stays stable while impressions shift the scores.
	feedCacheTTL = 30 * time.Minute
	// feedFirstPageTTL is how long the first page (offset 0) keeps serving the
	// same ranking, so reloading Home doesn't reshuffle it. An explicit refresh
	// re-ranks regardless.
	feedFirstPageTTL = 10 * time.Minute
	// minRowItems drops rows too thin to be worth a shelf.
	minRowItems = 3
	// maxRelatedRows caps the "Because you listened to" rows per page, keeping
	// the strongest seeds, so the page is not five rows of the same kind.
	maxRelatedRows = 2
	// maxDeepCutRows likewise caps the "Deep cuts from" rows.
	maxDeepCutRows = 2
	// madeForYouSize is the size of the "Made for you" feed block the home page
	// shows above the rows (the desktop requests Feed(20, 0)); rows leave out
	// those tracks.
	madeForYouSize = 20
	// extendLimit is how many autoplay tracks one Extend call returns.
	extendLimit = 20
)
