package dev.letsmoe.drift.core

import dev.letsmoe.drift.core.model.AlbumPage
import dev.letsmoe.drift.core.model.ArtistPage
import dev.letsmoe.drift.core.model.CollectionKind
import dev.letsmoe.drift.core.model.CoverColors
import dev.letsmoe.drift.core.model.DiscoverItem
import dev.letsmoe.drift.core.model.DownloadCollection
import dev.letsmoe.drift.core.model.DownloadItem
import dev.letsmoe.drift.core.model.DownloadLocationStatus
import dev.letsmoe.drift.core.model.DownloadPlace
import dev.letsmoe.drift.core.model.DownloadStatus
import dev.letsmoe.drift.core.model.DownloadSummary
import dev.letsmoe.drift.core.model.DownloadUpdate
import dev.letsmoe.drift.era.EraSeedKind
import dev.letsmoe.drift.core.model.HiddenItems
import dev.letsmoe.drift.core.model.HistoryPage
import dev.letsmoe.drift.core.model.Hole
import dev.letsmoe.drift.core.model.HomePage
import dev.letsmoe.drift.core.model.ImportOptions
import dev.letsmoe.drift.core.model.ImportProgress
import dev.letsmoe.drift.core.model.ImportResult
import dev.letsmoe.drift.core.model.ImportSourceKind
import dev.letsmoe.drift.core.model.ImportSummary
import dev.letsmoe.drift.core.model.Impression
import dev.letsmoe.drift.core.model.Item
import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.JamState
import dev.letsmoe.drift.core.model.LibraryPlaylist
import dev.letsmoe.drift.core.model.NewRelease
import dev.letsmoe.drift.core.model.LyricMatch
import dev.letsmoe.drift.core.model.Lyrics
import dev.letsmoe.drift.core.model.PartyDirective
import dev.letsmoe.drift.core.model.PartyObservation
import dev.letsmoe.drift.core.model.PlaylistPage
import dev.letsmoe.drift.core.model.PreviewSegment
import dev.letsmoe.drift.core.model.PlaylistSummary
import dev.letsmoe.drift.core.model.PlaylistTracks
import dev.letsmoe.drift.core.model.PodcastEpisodes
import dev.letsmoe.drift.core.model.PodcastPage
import dev.letsmoe.drift.core.model.QueueState
import dev.letsmoe.drift.core.model.QueueStep
import dev.letsmoe.drift.core.model.Feedback
import dev.letsmoe.drift.core.model.Recap
import dev.letsmoe.drift.core.model.RecapPeriod
import dev.letsmoe.drift.core.model.RecommendedItem
import dev.letsmoe.drift.core.model.RecommendedRow
import dev.letsmoe.drift.core.model.TrackFeedback
import dev.letsmoe.drift.core.model.RepeatMode
import dev.letsmoe.drift.core.model.RestoredQueue
import dev.letsmoe.drift.core.model.ResumePosition
import dev.letsmoe.drift.core.model.SavedItem
import dev.letsmoe.drift.core.model.SearchResults
import dev.letsmoe.drift.core.model.SmartDownloadStatus
import dev.letsmoe.drift.core.model.SmartPlaylist
import dev.letsmoe.drift.core.model.SmartPlaylistPage
import dev.letsmoe.drift.core.model.SmartPlaylistSummary
import dev.letsmoe.drift.core.model.SmartPreset
import dev.letsmoe.drift.core.model.SmartRules
import dev.letsmoe.drift.core.model.StorageUsage
import dev.letsmoe.drift.core.model.Steering
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.core.model.Vibe
import dev.letsmoe.drift.core.model.VibeMix
import dev.letsmoe.drift.core.model.YouTubeAccountStatus
import dev.letsmoe.drift.mobile.DownloadListener
import dev.letsmoe.drift.mobile.DownloadVolume
import dev.letsmoe.drift.mobile.ImportListener
import dev.letsmoe.drift.jam.JamNetwork
import dev.letsmoe.drift.jam.NearbyJamListener
import dev.letsmoe.drift.mobile.Core
import dev.letsmoe.drift.mobile.JamListener
import dev.letsmoe.drift.mobile.JamNearbySink
import dev.letsmoe.drift.mobile.JamPlatform
import dev.letsmoe.drift.mobile.Listener
import dev.letsmoe.drift.mobile.Mobile
import dev.letsmoe.drift.mobile.ReleaseListener
import dev.letsmoe.drift.mobile.UnavailableListener
import java.time.ZoneId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString

/**
 * Typed bridge to the Go core. Every call runs on [Dispatchers.IO] and throws when the core
 * reports an error. The core owns all logic; this class only encodes, decodes and forwards.
 */
class DriftCore(dataDirectory: String) {
    private val mutableQueueState = MutableStateFlow(QueueState.Empty)

    /** Latest queue snapshot, fed by the core's change listener and by every queue command. */
    val queueState: StateFlow<QueueState> = mutableQueueState.asStateFlow()

    private val mutableJamState = MutableStateFlow(JamState.Idle)

    /** Latest jam snapshot, fed by the core's jam listener once [useJamNetwork] ran. */
    val jamState: StateFlow<JamState> = mutableJamState.asStateFlow()

    private val core: Core = Mobile.open(dataDirectory, Listener { stateJson -> publishQueueState(stateJson) })

    private val dispatcher: CoroutineDispatcher = Dispatchers.IO

    init {
        useSystemTimeZone()
    }

    /**
     * Tells the recommendations which time zone the device is in, so they lean towards what is
     * played at this time of day. Called at startup and again when Home refreshes, as the zone can
     * change while the app lives. A zone name the core does not know falls back to its own.
     */
    fun useSystemTimeZone() {
        try {
            core.setRecommendationTimeZone(ZoneId.systemDefault().id)
        } catch (unknownZone: Exception) {
            core.setRecommendationTimeZone("")
        }
    }

    suspend fun refreshTimeZone() {
        call { useSystemTimeZone() }
    }

    private fun publishQueueState(stateJson: String) {
        mutableQueueState.value = DriftJson.decodeFromString<QueueState>(stateJson)
    }

    private suspend fun <T> call(block: () -> T): T = withContext(dispatcher) { block() }

    private suspend fun callQueue(block: () -> String): QueueState =
        call {
            val state = DriftJson.decodeFromString<QueueState>(block())
            mutableQueueState.value = state
            state
        }

    private suspend fun callStep(block: () -> String): QueueStep =
        call {
            val step = DriftJson.decodeFromString<QueueStep>(block())
            mutableQueueState.value = step.state
            step
        }

    fun close() {
        core.close()
    }

    /** Synchronous: only builds a loopback URL string. */
    fun streamUrl(videoId: String): String = core.streamURL(videoId)

    /** Synchronous: a flag. The next stream that is resolved follows it; downloads and the party speaker keep the best quality. */
    fun setDataSaver(enabled: Boolean) {
        core.setDataSaver(enabled)
    }

    /**
     * Decibels that bring [videoId] to the common loudness (at most +6, 0 when YouTube has no
     * measurement). Resolves the stream when the loudness is not remembered, which the player needs
     * next anyway.
     */
    suspend fun trackGain(videoId: String): Double = call { core.trackGain(videoId) }

    // Catalog

    suspend fun home(): HomePage = call { DriftJson.decodeFromString(core.home()) }

    suspend fun homeContinuation(token: String): HomePage = call { DriftJson.decodeFromString(core.homeContinuation(token)) }

    suspend fun search(query: String): SearchResults = call { DriftJson.decodeFromString(core.search(query)) }

    suspend fun searchPodcasts(query: String): SearchResults =
        call { DriftJson.decodeFromString(core.searchPodcasts(query)) }

    /**
     * Songs found by a remembered lyric line: those whose lyrics hold it first, with the line as a
     * snippet. [allowLrclib] lets the core read lyrics from lrclib.net for songs YouTube has none for.
     */
    suspend fun searchLyrics(query: String, allowLrclib: Boolean): List<LyricMatch> =
        call { DriftJson.decodeFromString(core.searchLyrics(query, allowLrclib)) }

    suspend fun searchSuggestions(query: String): List<String> =
        call { DriftJson.decodeFromString(core.searchSuggestions(query)) }

    suspend fun album(browseId: String): AlbumPage = call { DriftJson.decodeFromString(core.album(browseId)) }

    suspend fun playlist(browseId: String): PlaylistPage = call { DriftJson.decodeFromString(core.playlist(browseId)) }

    suspend fun playlistContinuation(token: String): PlaylistTracks =
        call { DriftJson.decodeFromString(core.playlistContinuation(token)) }

    suspend fun artist(browseId: String): ArtistPage = call { DriftJson.decodeFromString(core.artist(browseId)) }

    /** Every song of an artist, without disliked and hidden ones; reads up to a few hundred songs, so it can take a moment. */
    suspend fun artistSongs(browseId: String): List<Track> =
        call { DriftJson.decodeFromString(core.artistSongs(browseId)) }

    suspend fun radio(videoId: String): List<Track> = call { DriftJson.decodeFromString(core.radio(videoId)) }

    /**
     * Lyrics for [track], or null when no source has any. [allowLrclib] lets the core ask lrclib.net
     * when YouTube has no synced lyrics; that sends the track's metadata to a third party.
     */
    suspend fun trackLyrics(track: Track, allowLrclib: Boolean): Lyrics? =
        call { DriftJson.decodeFromString<Lyrics?>(core.trackLyrics(DriftJson.encodeToString(track), allowLrclib)) }

    suspend fun podcast(browseId: String): PodcastPage = call { DriftJson.decodeFromString(core.podcast(browseId)) }

    suspend fun podcastShows(): HomePage = call { DriftJson.decodeFromString(core.podcastShows()) }

    suspend fun podcastShowsContinuation(token: String): HomePage =
        call { DriftJson.decodeFromString(core.podcastShowsContinuation(token)) }

    suspend fun podcastContinuation(token: String): PodcastEpisodes =
        call { DriftJson.decodeFromString(core.podcastContinuation(token)) }

    // Library

    /** [rating] is 1 (like), -1 (dislike) or 0 (clear). */
    suspend fun setRating(track: Track, kind: ItemKind, rating: Int) {
        call { core.setRating(DriftJson.encodeToString(track), kind.wireName, rating.toLong()) }
    }

    suspend fun ratings(videoIds: List<String>): Map<String, Int> =
        call { DriftJson.decodeFromString(core.ratings(DriftJson.encodeToString(videoIds))) }

    suspend fun likedTracks(): List<Track> = call { DriftJson.decodeFromString(core.likedTracks()) }

    suspend fun playlists(): List<PlaylistSummary> = call { DriftJson.decodeFromString(core.playlists()) }

    suspend fun libraryPlaylist(id: String): LibraryPlaylist =
        call { DriftJson.decodeFromString(core.libraryPlaylist(id)) }

    suspend fun createPlaylist(name: String): LibraryPlaylist =
        call { DriftJson.decodeFromString(core.createPlaylist(name)) }

    suspend fun renamePlaylist(id: String, name: String, description: String) {
        call { core.renamePlaylist(id, name, description) }
    }

    suspend fun deletePlaylist(id: String) {
        call { core.deletePlaylist(id) }
    }

    suspend fun smartPlaylists(): List<SmartPlaylistSummary> =
        call { DriftJson.decodeFromString(core.smartPlaylists()) }

    suspend fun smartPlaylist(id: String): SmartPlaylistPage =
        call { DriftJson.decodeFromString(core.smartPlaylist(id)) }

    suspend fun createSmartPlaylist(name: String, rules: SmartRules): SmartPlaylist =
        call { DriftJson.decodeFromString(core.createSmartPlaylist(name, DriftJson.encodeToString(rules))) }

    suspend fun updateSmartPlaylist(id: String, name: String, rules: SmartRules) {
        call { core.updateSmartPlaylist(id, name, DriftJson.encodeToString(rules)) }
    }

    suspend fun deleteSmartPlaylist(id: String) {
        call { core.deleteSmartPlaylist(id) }
    }

    /** How many songs [rules] select, at most their limit. */
    suspend fun countSmartRules(rules: SmartRules): Int =
        call { core.countSmartRules(DriftJson.encodeToString(rules)).toInt() }

    suspend fun smartPlaylistPresets(): List<SmartPreset> =
        call { DriftJson.decodeFromString(core.smartPlaylistPresets()) }

    suspend fun addSmartPlaylistPreset(presetId: String): SmartPlaylist =
        call { DriftJson.decodeFromString(core.addSmartPlaylistPreset(presetId)) }

    suspend fun addToPlaylist(id: String, tracks: List<Track>) {
        call { core.addToPlaylist(id, DriftJson.encodeToString(tracks)) }
    }

    suspend fun insertIntoPlaylist(id: String, tracks: List<Track>, index: Int) {
        call { core.insertIntoPlaylist(id, DriftJson.encodeToString(tracks), index.toLong()) }
    }

    suspend fun removeFromPlaylist(id: String, entryId: Long) {
        call { core.removeFromPlaylist(id, entryId) }
    }

    suspend fun movePlaylistEntry(id: String, entryId: Long, newIndex: Int) {
        call { core.movePlaylistEntry(id, entryId, newIndex.toLong()) }
    }

    suspend fun save(item: Item) {
        call { core.save(DriftJson.encodeToString(item)) }
    }

    suspend fun unsave(kind: ItemKind, id: String) {
        call { core.unsave(kind.wireName, id) }
    }

    suspend fun isSaved(kind: ItemKind, id: String): Boolean = call { core.isSaved(kind.wireName, id) }

    suspend fun savedItems(): List<SavedItem> = call { DriftJson.decodeFromString(core.savedItems()) }

    /** Returns the play id to pass to [updatePlay]. */
    suspend fun startPlay(track: Track, kind: ItemKind, playContext: String): Long =
        call { core.startPlay(DriftJson.encodeToString(track), kind.wireName, playContext) }

    suspend fun updatePlay(playId: Long, progressSeconds: Int, completed: Boolean) {
        call { core.updatePlay(playId, progressSeconds.toLong(), completed) }
    }

    suspend fun resumePosition(videoId: String): ResumePosition =
        call { DriftJson.decodeFromString(core.resumePosition(videoId)) }

    suspend fun recentTracks(limit: Int): List<Track> = call { DriftJson.decodeFromString(core.recentTracks(limit.toLong())) }

    /** One page of the listening history, newest first; pass the previous page's cursor, empty for the first. */
    suspend fun history(cursor: String, limit: Int): HistoryPage =
        call { DriftJson.decodeFromString(core.history(cursor, limit.toLong())) }

    /** The listening of the current [period] in [timeZoneId] (an IANA name) next to the one before; top lists hold [limit] entries. */
    suspend fun recap(period: RecapPeriod, timeZoneId: String, limit: Int): Recap =
        call { DriftJson.decodeFromString(core.recap(period.wireName, timeZoneId, limit.toLong())) }

    suspend fun recentSearches(limit: Int): List<String> =
        call { DriftJson.decodeFromString(core.recentSearches(limit.toLong())) }

    suspend fun clearSearches() {
        call { core.clearSearches() }
    }

    suspend fun recordImpressions(impressions: List<Impression>) {
        call { core.recordImpressions(DriftJson.encodeToString(impressions)) }
    }

    // Queue

    suspend fun queueState(): QueueState = callQueue { core.queueState() }

    /** Brings back the queue of the last run when the queue is still empty; the state is published like any other. */
    suspend fun restoreQueue(): RestoredQueue =
        call {
            val restored = DriftJson.decodeFromString<RestoredQueue>(core.restoreQueue())
            mutableQueueState.value = restored.state
            restored
        }

    /** Remembers how far into the queue entry [entryId] the player is, for the next [restoreQueue]. */
    suspend fun saveQueuePosition(entryId: Long, seconds: Int) = call { core.saveQueuePosition(entryId, seconds.toLong()) }

    suspend fun queuePlay(tracks: List<Track>, kind: ItemKind, startIndex: Int, playContext: String): QueueState =
        callQueue { core.queuePlay(DriftJson.encodeToString(tracks), kind.wireName, startIndex.toLong(), playContext) }

    suspend fun queuePlayNext(tracks: List<Track>): QueueState =
        callQueue { core.queuePlayNext(DriftJson.encodeToString(tracks)) }

    suspend fun queueInsert(tracks: List<Track>, index: Int): QueueState =
        callQueue { core.queueInsert(DriftJson.encodeToString(tracks), index.toLong()) }

    suspend fun queueAdd(tracks: List<Track>): QueueState = callQueue { core.queueAdd(DriftJson.encodeToString(tracks)) }

    suspend fun queueRemove(entryId: Long): QueueState = callQueue { core.queueRemove(entryId) }

    suspend fun queueMove(entryId: Long, newIndex: Int): QueueState = callQueue { core.queueMove(entryId, newIndex.toLong()) }

    suspend fun queueJump(entryId: Long): QueueState = callQueue { core.queueJump(entryId) }

    suspend fun queueClear(): QueueState = callQueue { core.queueClear() }

    suspend fun queueNext(): QueueStep = callStep { core.queueNext() }

    suspend fun queueAdvance(): QueueStep = callStep { core.queueAdvance() }

    suspend fun queuePrevious(): QueueState = callQueue { core.queuePrevious() }

    suspend fun queueSetShuffle(enabled: Boolean): QueueState = callQueue { core.queueSetShuffle(enabled) }

    suspend fun queueSetRepeat(mode: RepeatMode): QueueState = callQueue { core.queueSetRepeat(mode.wireName) }

    suspend fun queueSetAutoplay(enabled: Boolean): QueueState = callQueue { core.queueSetAutoplay(enabled) }

    // Recommendations

    suspend fun recommendedRows(rowLimit: Int, perRow: Int): List<RecommendedRow> =
        call { DriftJson.decodeFromString(core.recommendedRows(rowLimit.toLong(), perRow.toLong())) }

    suspend fun recommendedFeed(limit: Int, offset: Int, refresh: Boolean): List<RecommendedItem> =
        call { DriftJson.decodeFromString(core.recommendedFeed(limit.toLong(), offset.toLong(), refresh)) }

    /** Tells the recommender "more of this" or "less like this" about [track]; [Feedback.None] takes it back. */
    suspend fun setRecommendationFeedback(track: Track, kind: ItemKind, feedback: Feedback) {
        call { core.setRecommendationFeedback(DriftJson.encodeToString(track), kind.wireName, feedback.wireName) }
    }

    suspend fun recommendationFeedback(videoIds: List<String>): Map<String, TrackFeedback> =
        call { DriftJson.decodeFromString(core.recommendationFeedback(DriftJson.encodeToString(videoIds))) }

    // Hidden songs and artists

    /** Never recommends or plays [track] again; the queue skips it, searching and opening it still work. */
    suspend fun hideSong(track: Track) {
        call { core.hideSong(DriftJson.encodeToString(track)) }
    }

    /** Hides [artistId] and every song of theirs, featured ones included. */
    suspend fun hideArtist(artistId: String, name: String) {
        call { core.hideArtist(artistId, name) }
    }

    suspend fun unhideSong(videoId: String) {
        call { core.unhideSong(videoId) }
    }

    suspend fun unhideArtist(artistId: String) {
        call { core.unhideArtist(artistId) }
    }

    suspend fun hiddenItems(): HiddenItems = call { DriftJson.decodeFromString(core.hiddenItems()) }

    // Unavailable songs

    /** The videos YouTube refuses to play for this viewer (a region lock), remembered for a week or until one plays again. */
    suspend fun unavailableVideoIds(): List<String> =
        call { DriftJson.decodeFromString(core.unavailableVideoIDs()) }

    /** After a playback error: true when the song is region locked rather than the connection failing. */
    suspend fun isTrackUnavailable(videoId: String): Boolean = call { core.isTrackUnavailable(videoId) }

    /** [onChange] hears the whole set whenever it changes, on a core thread; a later call replaces the listener. */
    fun listenToUnavailable(onChange: (List<String>) -> Unit) {
        core.setUnavailableListener(
            UnavailableListener { videoIdsJson -> onChange(DriftJson.decodeFromString<List<String>>(videoIdsJson)) },
        )
    }

    suspend fun recommendationSteering(): Steering =
        call { DriftJson.decodeFromString(core.recommendationSteering()) }

    /**
     * Stores the steering. The core drops its memoized feed and replaces the upcoming autoplay and
     * magic shuffle entries of the queue, so the feed has to be loaded again afterwards.
     */
    suspend fun setRecommendationSteering(steering: Steering) {
        call { core.setRecommendationSteering(steering.novelty, steering.energy) }
    }

    // Discover

    /**
     * One page of songs to preview, never ones the user played, liked or was shown lately. Offset 0
     * starts a new session. Each preview is the cached heat map's window or the estimate.
     */
    suspend fun discoverPage(limit: Int, offset: Int, refresh: Boolean): List<DiscoverItem> =
        call { DriftJson.decodeFromString(core.discoverPage(limit.toLong(), offset.toLong(), refresh)) }

    /** The preview of [track] from YouTube's most replayed curve; the estimate when there is none. */
    suspend fun discoverPreview(track: Track): PreviewSegment =
        call { DriftJson.decodeFromString(core.discoverPreview(DriftJson.encodeToString(track))) }

    /**
     * Teaches the recommendations what a preview was worth: [watchedSeconds] under 5 is a mild
     * negative, 15 or more a positive. Leaves no play history. Returns what the core counted it as.
     */
    suspend fun recordDiscoverView(track: Track, source: String, watchedSeconds: Double): String =
        call { core.recordDiscoverView(DriftJson.encodeToString(track), source, watchedSeconds) }

    // Rabbit hole

    /** Starts a rabbit hole at an artist and makes it the core's current one. */
    suspend fun holeStart(artistId: String): Hole = call { DriftJson.decodeFromString(core.holeStart(artistId)) }

    /** Adds up to [steps] steps to the current hole; [Hole.ended] says when nothing is left to add. */
    suspend fun holeExtend(steps: Int): Hole = call { DriftJson.decodeFromString(core.holeExtend(steps.toLong())) }

    /** Picks another candidate for a step and rebuilds the steps after it. */
    suspend fun holeChoose(stepIndex: Int, candidateIndex: Int): Hole =
        call { DriftJson.decodeFromString(core.holeChoose(stepIndex.toLong(), candidateIndex.toLong())) }

    /** The current hole, which autoplay keeps extending while it plays; null before one was started. */
    suspend fun holeState(): Hole? = call { DriftJson.decodeFromString<Hole?>(core.holeState()) }

    /**
     * Plays the current hole from step [fromStep] on, starting at that step's song number
     * [trackIndex]; its queue context is [Hole.queueContext].
     */
    suspend fun holePlay(fromStep: Int, trackIndex: Int): QueueState =
        callQueue { core.holePlayTrack(fromStep.toLong(), trackIndex.toLong()) }

    // Era radio

    /** The decades (first years, oldest first) an artist released music in. */
    suspend fun eraDecades(artistId: String): List<Int> =
        call { DriftJson.decodeFromString(core.eraDecades(artistId)) }

    /**
     * Replaces the queue with an era radio of [decade] (1980 for the 80s) and starts it. [seedId] is
     * the artist's browse ID, or empty for a genre, whose words are [seedName]. The queue context
     * is `era:<decade>:<kind>:<seed>`.
     */
    suspend fun eraStart(seedKind: EraSeedKind, seedId: String, seedName: String, decade: Int): QueueState =
        callQueue { core.eraStart(seedKind.wireName, seedId, seedName, decade.toLong()) }

    // Vibe mix

    /** Reads a phrase such as "rainy sunday": its name, colour themes and known words. Needs no network. */
    suspend fun vibeInterpret(phrase: String): Vibe =
        call { DriftJson.decodeFromString(core.vibeInterpret(phrase)) }

    /** Builds a mix for [phrase] from searches, matching playlists, the user's songs and their taste. */
    suspend fun vibeMix(phrase: String): VibeMix = call { DriftJson.decodeFromString(core.vibeMix(phrase)) }

    /**
     * Replaces the queue with the [tracks] of the mix built for [phrase] and starts at [startIndex].
     * The queue context is `vibe:<phrase>`, and autoplay then keeps adding songs for the phrase.
     */
    suspend fun vibePlay(phrase: String, tracks: List<Track>, startIndex: Int): QueueState =
        callQueue { core.vibePlay(phrase, DriftJson.encodeToString(tracks), startIndex.toLong()) }

    // Import

    /**
     * Counts what a source holds: a file path for a Spotify data export or Exportify file, Apple
     * Music's privacy export, Deezer's spreadsheet or a Last.fm CSV, or a link for a public Spotify
     * or Deezer playlist or album. [sourceKind] says which.
     */
    suspend fun previewImport(sourceKind: ImportSourceKind, pathOrUrl: String): ImportSummary =
        call { DriftJson.decodeFromString(core.previewImport(sourceKind.wireName, pathOrUrl)) }

    /**
     * Starts an import of any source in the background; [listener] hears its progress and its end.
     * Throws when the import cannot start, e.g. because another one is running.
     */
    suspend fun startImport(
        sourceKind: ImportSourceKind,
        pathOrUrl: String,
        options: ImportOptions,
        listener: ImportEventListener,
    ) {
        call {
            core.spotifyImport(sourceKind.wireName, pathOrUrl, DriftJson.encodeToString(options), importBridge(listener))
        }
    }

    /** Stops the running import; without one it does nothing. */
    suspend fun cancelImport() {
        call { core.spotifyCancelImport() }
    }

    /** Validates a music.youtube.com Cookie header and stores it for library import. */
    suspend fun youTubeSignIn(cookieHeader: String): YouTubeAccountStatus =
        call { DriftJson.decodeFromString(core.youTubeSignIn(cookieHeader)) }

    /** The stored sign-in; makes no network request. */
    suspend fun youTubeAccount(): YouTubeAccountStatus = call { DriftJson.decodeFromString(core.youTubeAccount()) }

    suspend fun youTubeSignOut() {
        call { core.youTubeSignOut() }
    }

    /** Counts the signed-in account's library. */
    suspend fun youTubePreview(): ImportSummary = call { DriftJson.decodeFromString(core.youTubePreview()) }

    /** Imports the account's library in the background; run it again to re-sync. */
    suspend fun youTubeImport(options: ImportOptions, listener: ImportEventListener) {
        call { core.youTubeImport(DriftJson.encodeToString(options), importBridge(listener)) }
    }

    private fun importBridge(listener: ImportEventListener): ImportListener =
        object : ImportListener {
            override fun onImportProgress(progressJson: String) {
                listener.onProgress(DriftJson.decodeFromString<ImportProgress>(progressJson))
            }

            override fun onImportDone(resultJson: String, errorMessage: String) {
                if (errorMessage.isNotEmpty()) {
                    listener.onFailed(errorMessage)
                    return
                }
                listener.onFinished(DriftJson.decodeFromString<ImportResult>(resultJson))
            }
        }

    // Downloads

    /** [onUpdate] hears every download change on a core thread; a later call replaces the listener. */
    fun listenToDownloads(onUpdate: (DownloadUpdate) -> Unit) {
        core.setDownloadListener(
            DownloadListener { updateJson -> onUpdate(DriftJson.decodeFromString<DownloadUpdate>(updateJson)) },
        )
    }

    // New releases

    /** Albums and singles of followed and loved artists that Drift first saw in the last 60 days, newest first. */
    suspend fun newReleases(): List<NewRelease> = call { DriftJson.decodeFromString(core.releases()) }

    /** Reads the artists' pages now; returns the releases seen for the first time. Fails when offline. */
    suspend fun refreshNewReleases(): List<NewRelease> =
        call { DriftJson.decodeFromString(core.refreshReleases()) }

    suspend fun markNewReleasesSeen(ids: List<String>) {
        call { core.markReleasesSeen(DriftJson.encodeToString(ids)) }
    }

    suspend fun markAllNewReleasesSeen() {
        call { core.markAllReleasesSeen() }
    }

    /** The unseen releases no notification announced yet; each release is returned once. */
    suspend fun takeReleaseAnnouncements(): List<NewRelease> =
        call { DriftJson.decodeFromString(core.takeReleaseAnnouncements()) }

    /** [onFound] hears the releases the core's own refresh finds, on a core thread; a later call replaces the listener. */
    fun listenToNewReleases(onFound: (List<NewRelease>) -> Unit) {
        core.setReleaseListener(
            ReleaseListener { releasesJson -> onFound(DriftJson.decodeFromString<List<NewRelease>>(releasesJson)) },
        )
    }

    /** [kind] is [ItemKind.Song] or [ItemKind.Episode]. */
    suspend fun downloadTracks(tracks: List<Track>, kind: ItemKind) {
        call { core.downloadTracks(DriftJson.encodeToString(tracks), kind.wireName) }
    }

    /** With [keep] the collection stays in sync as it changes. [id] is "liked" for likes. */
    suspend fun downloadCollection(kind: CollectionKind, id: String, keep: Boolean) {
        call { core.downloadCollection(kind.wireName, id, keep) }
    }

    /** Re-reads a downloaded collection; call when its page opens. */
    suspend fun refreshDownloadedCollection(kind: CollectionKind, id: String) {
        call { core.refreshDownloadedCollection(kind.wireName, id) }
    }

    /** Forgets the collection and deletes the files nothing else needs. */
    suspend fun removeDownloadedCollection(kind: CollectionKind, id: String) {
        call { core.removeDownloadedCollection(kind.wireName, id) }
    }

    suspend fun cancelDownload(videoId: String) {
        call { core.cancelDownload(videoId) }
    }

    suspend fun retryDownload(videoId: String) {
        call { core.retryDownload(videoId) }
    }

    suspend fun deleteDownload(videoId: String) {
        call { core.deleteDownload(videoId) }
    }

    suspend fun deleteAllDownloads() {
        call { core.deleteAllDownloads() }
    }

    suspend fun pauseDownloads() {
        call { core.pauseDownloads() }
    }

    suspend fun resumeDownloads() {
        call { core.resumeDownloads() }
    }

    /** Lets the app veto downloading, e.g. on mobile data; running transfers resume when allowed again. */
    suspend fun setAllowDownloads(allowed: Boolean) {
        call { core.setAllowDownloads(allowed) }
    }

    /** Lets downloads ask lrclib.net for lyrics too; YouTube's lyrics are always kept for offline use. */
    suspend fun setAllowLrclibForDownloads(allowed: Boolean) {
        call { core.setAllowLRCLIBForDownloads(allowed) }
    }

    /** The states of [videoIds]; videos that were never queued are absent. */
    suspend fun downloadStates(videoIds: List<String>): Map<String, DownloadStatus> =
        call { DriftJson.decodeFromString(core.downloadStates(DriftJson.encodeToString(videoIds))) }

    /** Queued, running and failed downloads. */
    suspend fun downloadQueue(): List<DownloadItem> = call { DriftJson.decodeFromString(core.downloadQueue()) }

    /** Downloaded tracks with the local cover as thumbnail, playable offline. */
    suspend fun downloadedTracks(): List<Track> = call { DriftJson.decodeFromString(core.downloadedTracks()) }

    suspend fun downloadedCollections(): List<DownloadCollection> =
        call { DriftJson.decodeFromString(core.downloadedCollections()) }

    suspend fun downloadSummary(): DownloadSummary = call { DriftJson.decodeFromString(core.downloadSummary()) }

    suspend fun storageUsage(): StorageUsage = call { DriftJson.decodeFromString(core.storageUsage()) }

    /**
     * Hands the core the shared Music folder, or null when the device has none. Call it once at
     * startup: downloads meant for the Music folder wait until it is there.
     */
    fun useDownloadVolume(volume: DownloadVolume?) {
        core.setDownloadVolume(volume)
    }

    suspend fun downloadLocation(): DownloadLocationStatus =
        call { DriftJson.decodeFromString(core.downloadLocation()) }

    /** Keeps new downloads in [place] and moves the finished ones there in the background. */
    suspend fun setDownloadLocation(place: DownloadPlace) {
        call { core.setDownloadLocation(place.wireName) }
    }

    /** On, the most played songs and newest likes are downloaded within the limit; off, their files go. */
    suspend fun setSmartDownloads(enabled: Boolean) {
        call { core.setSmartDownloads(enabled) }
    }

    /** At least 100 MB; the smart set is fitted to it right away when smart downloads are on. */
    suspend fun setSmartDownloadLimit(megabytes: Int) {
        call { core.setSmartDownloadLimit(megabytes.toLong()) }
    }

    suspend fun smartDownloadStatus(): SmartDownloadStatus =
        call { DriftJson.decodeFromString(core.smartDownloadStatus()) }

    /** The smart set's videos, highest priority first. */
    suspend fun smartDownloadVideoIds(): List<String> =
        call { DriftJson.decodeFromString(core.smartDownloadVideoIDs()) }

    // Jam

    /** Hands the core the device's network for jams; call it before the first jam call. */
    fun useJamNetwork(network: JamNetwork) {
        core.setJamPlatform(jamPlatformOf(network))
        core.setJamListener(JamListener { stateJson -> mutableJamState.value = DriftJson.decodeFromString<JamState>(stateJson) })
    }

    private fun jamPlatformOf(network: JamNetwork): JamPlatform =
        object : JamPlatform {
            override fun localAddress(): String = network.localAddress()

            override fun advertise(instance: String, port: Long, hostName: String) {
                network.advertise(instance, port.toInt(), hostName)
            }

            override fun stopAdvertising() = network.stopAdvertising()

            override fun startBrowsing(sink: JamNearbySink) {
                network.startBrowsing(
                    object : NearbyJamListener {
                        override fun found(instance: String, hostName: String, address: String) =
                            sink.found(instance, hostName, address)

                        override fun lost(instance: String) = sink.lost(instance)
                    },
                )
            }

            override fun stopBrowsing() = network.stopBrowsing()
        }

    /** Opens a jam of the user's own and announces it on the local network. */
    suspend fun jamHost(name: String): JamState = call {
        val state = DriftJson.decodeFromString<JamState>(core.jamHost(name))
        mutableJamState.value = state
        state
    }

    /** Joins the jam a join code, or the text of its QR code, points to. */
    suspend fun jamJoin(code: String, name: String) {
        call { core.jamJoin(code, name) }
    }

    /** Joins a jam from the nearby list; its host has to let the user in. */
    suspend fun jamJoinNearby(nearbyId: String, name: String) {
        call { core.jamJoinNearby(nearbyId, name) }
    }

    suspend fun jamLeave() {
        call { core.jamLeave() }
    }

    suspend fun jamApprove(requestId: String) {
        call { core.jamApprove(requestId) }
    }

    suspend fun jamDecline(requestId: String) {
        call { core.jamDecline(requestId) }
    }

    /** Queues tracks in the jam; a guest's adds wait for a connection when there is none. */
    suspend fun jamAdd(tracks: List<Track>) {
        call { core.jamAdd(DriftJson.encodeToString(tracks)) }
    }

    suspend fun jamStartBrowsing() {
        call { core.jamStartBrowsing() }
    }

    suspend fun jamStopBrowsing() {
        call { core.jamStopBrowsing() }
    }

    /** Tells the guests what the host's player does. */
    suspend fun jamReportPlayback(entryId: Long, paused: Boolean, positionSeconds: Double) {
        call { core.jamReportPlayback(entryId, paused, positionSeconds) }
    }

    // Party speaker

    /** Turns the party speaker on or off for the whole jam; host only. */
    suspend fun jamSetParty(enabled: Boolean) {
        call { core.jamSetParty(enabled) }
    }

    /** Schedules an entry from a position on every phone; host only. */
    suspend fun jamPartyPlay(entryId: Long, videoId: String, positionSeconds: Double) {
        call { core.jamPartyPlay(entryId, videoId, positionSeconds) }
    }

    suspend fun jamPartyPause() {
        call { core.jamPartyPause() }
    }

    suspend fun jamPartyResume() {
        call { core.jamPartyResume() }
    }

    suspend fun jamPartySeek(positionSeconds: Double) {
        call { core.jamPartySeek(positionSeconds) }
    }

    /** What the player should do to follow the schedule, given what it does now. */
    suspend fun jamPartyStep(observation: PartyObservation): PartyDirective = call {
        DriftJson.decodeFromString(core.jamPartyStep(DriftJson.encodeToString(observation)))
    }

    /** Tells the core about this phone's audio path: the platform's reported delay and the extra one it does not know. */
    suspend fun jamPartySetOutput(hardwareMillis: Double, extraMillis: Double) {
        call { core.jamPartySetOutput(hardwareMillis, extraMillis) }
    }

    /** Where this phone plays a song from in the party speaker: its own stream, or the host's file. */
    suspend fun jamPartyStreamUrl(videoId: String): String = call { core.jamPartyStreamURL(videoId) }

    suspend fun jamRequestTick() {
        call { core.jamRequestTick() }
    }

    /** Nanoseconds from now until a host time; 0 once it has passed. */
    suspend fun jamPartyUntilNanos(hostNanos: Long): Long = call { core.jamPartyUntilNanos(hostNanos) }

    // Artwork

    suspend fun coverColors(url: String): CoverColors = call { DriftJson.decodeFromString(core.coverColors(url)) }
}

/** Receives the events of a running import, on a core thread. */
interface ImportEventListener {
    fun onProgress(progress: ImportProgress)

    fun onFinished(result: ImportResult)

    /** [message] is [IMPORT_CANCELLED_MESSAGE] when the user cancelled. */
    fun onFailed(message: String)
}

/** What the core reports when an import was cancelled. */
const val IMPORT_CANCELLED_MESSAGE = "cancelled"
