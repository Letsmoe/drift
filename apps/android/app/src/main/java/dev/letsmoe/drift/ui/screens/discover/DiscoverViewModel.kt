package dev.letsmoe.drift.ui.screens.discover

import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.DiscoverItem
import dev.letsmoe.drift.core.model.Feedback
import dev.letsmoe.drift.core.model.PreviewSegment
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.discover.PreviewOutcome
import dev.letsmoe.drift.discover.PreviewPlayback
import dev.letsmoe.drift.discover.PreviewPlayer
import dev.letsmoe.drift.discover.WatchTimer
import dev.letsmoe.drift.discover.previewOutcomeOf
import dev.letsmoe.drift.discover.shouldReportView
import dev.letsmoe.drift.player.PlayerController
import dev.letsmoe.drift.recommendations.FeedbackState
import dev.letsmoe.drift.recommendations.SteeringState
import dev.letsmoe.drift.ui.describeError
import dev.letsmoe.drift.ui.screens.common.LoadState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val PAGE_SIZE = 12
private const val LOAD_MORE_DISTANCE = 4

// How many pages ahead get their most replayed window looked up while the current one plays.
private const val REFINE_AHEAD = 2

// The first page waits this long for its window before it plays the estimate.
private const val FIRST_PREVIEW_WAIT_MS = 2_500L
private const val LOG_TAG = "Discover"
private const val FULL_SONG_CONTEXT = "discover"

/**
 * Discover: a feed of songs the user has not met, each previewed for its catchiest stretch.
 *
 * Decision: previews run on their own [PreviewPlayer], not through the queue. The queue's player
 * would report every preview as a play (history, "recently played", the recommendation signals)
 * and would rewrite the queue the user built. Instead Discover pauses the queue's song while it is
 * open and continues it when the user leaves (unless they chose "Play full song"), and what a
 * preview taught the recommender goes through [DriftCore.recordDiscoverView] only.
 */
class DiscoverViewModel(
    private val core: DriftCore,
    private val previewPlayer: PreviewPlayer,
    private val playerController: PlayerController,
    private val feedbackState: FeedbackState,
    steeringState: SteeringState,
    private val applicationScope: CoroutineScope,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) : ViewModel() {
    private val mutableState = MutableStateFlow<LoadState<List<DiscoverItem>>>(LoadState.Loading)
    val state: StateFlow<LoadState<List<DiscoverItem>>> = mutableState.asStateFlow()

    private val mutableSession = MutableStateFlow(0)

    /** Changes whenever the feed starts over, so the pager starts at its first page again. */
    val session: StateFlow<Int> = mutableSession.asStateFlow()

    private val mutableHasEnded = MutableStateFlow(false)

    /** True once the core has no more songs to offer. */
    val hasEnded: StateFlow<Boolean> = mutableHasEnded.asStateFlow()

    val playback: StateFlow<PreviewPlayback> = previewPlayer.playback

    private val mutableAdvanceRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Asks the screen to move on to the next page, after "Less like this". */
    val advanceRequests: SharedFlow<Unit> = mutableAdvanceRequests.asSharedFlow()

    private val timers = mutableMapOf<String, WatchTimer>()
    private val reported = mutableMapOf<String, PreviewOutcome>()
    private val failedVideoIds = mutableSetOf<String>()
    private val refinedVideoIds = mutableSetOf<String>()

    private var currentIndex = 0
    private var startedVideoId: String? = null
    private var isOpen = false
    private var resumeQueueOnLeave = false
    private var wasPlayingInBackground = false
    private var isLoadingMore = false
    private var loadJob: Job? = null

    init {
        load()
        viewModelScope.launch { previewPlayer.playback.collect { playback -> syncTimer(playback) } }
        viewModelScope.launch { steeringState.applied.collect { restart() } }
    }

    // Feed

    fun retry() {
        mutableState.value = LoadState.Loading
        load()
    }

    private fun restart() {
        finishCurrentPage()
        previewPlayer.pause()
        startedVideoId = null
        currentIndex = 0
        mutableState.value = LoadState.Loading
        mutableSession.value = mutableSession.value + 1
        load(refresh = true)
    }

    private fun load(refresh: Boolean = false) {
        loadJob?.cancel()
        mutableHasEnded.value = false
        loadJob = viewModelScope.launch {
            try {
                val items = core.discoverPage(PAGE_SIZE, 0, refresh)
                mutableState.value = LoadState.Content(items)
                mutableHasEnded.value = items.isEmpty()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                mutableState.value = LoadState.Error(describeError(error))
            }
        }
    }

    private fun loadMore() {
        val current = items()
        if (isLoadingMore || mutableHasEnded.value || current.isEmpty()) {
            return
        }
        isLoadingMore = true
        viewModelScope.launch {
            try {
                val next = core.discoverPage(PAGE_SIZE, current.size, false)
                val known = current.map { discoverItem -> discoverItem.track.videoId }.toSet()
                val fresh = next.filter { discoverItem -> discoverItem.track.videoId !in known }
                mutableHasEnded.value = fresh.isEmpty()
                mutableState.value = LoadState.Content(current + fresh)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Log.w(LOG_TAG, "loading more failed", error)
            } finally {
                isLoadingMore = false
            }
        }
    }

    private fun items(): List<DiscoverItem> {
        val loaded = mutableState.value
        if (loaded is LoadState.Content) {
            return loaded.data
        }
        return emptyList()
    }

    // Session: while the screen is open

    /** The screen opened: takes the speakers from the queue's song and gets the previews ready. */
    fun enter() {
        if (isOpen) {
            return
        }
        isOpen = true
        resumeQueueOnLeave = playerController.pauseIfPlaying()
        previewPlayer.open()
    }

    /** The screen closed: tells the recommender what was heard, stops the previews, gives the queue back. */
    fun leave() {
        if (!isOpen) {
            return
        }
        isOpen = false
        finishCurrentPage()
        startedVideoId = null
        previewPlayer.close()
        if (resumeQueueOnLeave) {
            playerController.resumePaused()
        }
        resumeQueueOnLeave = false
    }

    /** The page [index] came to rest on screen: ends the page before it and starts this one. */
    fun onPageSettled(index: Int) {
        val all = items()
        val item = all.getOrNull(index)
        if (item == null || !isOpen) {
            return
        }
        if (item.track.videoId == startedVideoId) {
            return
        }
        finishCurrentPage()
        currentIndex = index
        startedVideoId = item.track.videoId
        viewModelScope.launch { startPreview(item) }
        if (index >= all.size - LOAD_MORE_DISTANCE) {
            loadMore()
        }
    }

    private suspend fun startPreview(item: DiscoverItem) {
        val segment = firstPreviewSegment(item)
        if (startedVideoId != item.track.videoId) {
            return
        }
        previewPlayer.play(item.track, segment)
        prepareAhead()
    }

    // The first page has had no head start to look its window up, so it may wait a moment.
    private suspend fun firstPreviewSegment(item: DiscoverItem): PreviewSegment {
        if (item.track.videoId in refinedVideoIds || currentIndex > 0) {
            return item.preview
        }
        val refined = withTimeoutOrNull(FIRST_PREVIEW_WAIT_MS) { refine(item.track) }
        if (refined == null) {
            return item.preview
        }
        return refined
    }

    // Buffers the next page and looks up the windows of the pages after it.
    private fun prepareAhead() {
        val all = items()
        val next = all.getOrNull(currentIndex + 1)
        if (next != null) {
            previewPlayer.prepare(next.track, next.preview)
        }
        for (ahead in 1..REFINE_AHEAD) {
            val upcoming = all.getOrNull(currentIndex + ahead)
            if (upcoming != null) {
                viewModelScope.launch { refineAndStore(upcoming) }
            }
        }
    }

    private suspend fun refineAndStore(item: DiscoverItem) {
        if (item.track.videoId in refinedVideoIds) {
            return
        }
        val refined = refine(item.track)
        if (refined == null) {
            return
        }
        replacePreview(refined)
        // The page behind the current one may be the one that was prepared with the estimate.
        val following = items().getOrNull(currentIndex + 1)
        if (following != null && following.track.videoId == refined.videoId) {
            previewPlayer.stopPreparedPage()
            previewPlayer.prepare(following.track, refined)
        }
    }

    private suspend fun refine(track: Track): PreviewSegment? {
        try {
            val segment = core.discoverPreview(track)
            refinedVideoIds.add(track.videoId)
            replacePreview(segment)
            return segment
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Log.w(LOG_TAG, "looking up the preview of ${track.videoId} failed", error)
            return null
        }
    }

    private fun replacePreview(segment: PreviewSegment) {
        val loaded = mutableState.value
        if (loaded !is LoadState.Content) {
            return
        }
        mutableState.value = LoadState.Content(
            loaded.data.map { discoverItem ->
                if (discoverItem.track.videoId == segment.videoId) {
                    discoverItem.copy(preview = segment)
                } else {
                    discoverItem
                }
            },
        )
    }

    // Watch time and signals

    private fun syncTimer(playback: PreviewPlayback) {
        val videoId = playback.videoId
        if (videoId == null) {
            return
        }
        if (playback.hasFailed) {
            failedVideoIds.add(videoId)
        }
        if (videoId != startedVideoId) {
            return
        }
        val timer = timers.getOrPut(videoId) { WatchTimer() }
        if (playback.isPlaying) {
            timer.start(clock())
            return
        }
        timer.pause(clock())
    }

    /** Stops counting the page that is on screen and reports what it was worth. */
    private fun finishCurrentPage() {
        val videoId = startedVideoId
        val item = items().firstOrNull { discoverItem -> discoverItem.track.videoId == videoId }
        if (videoId == null || item == null) {
            return
        }
        val timer = timers.getOrPut(videoId) { WatchTimer() }
        timer.pause(clock())
        if (videoId in failedVideoIds) {
            return
        }
        reportView(item, timer.watchedSeconds(clock()))
    }

    private fun reportView(item: DiscoverItem, watchedSeconds: Double) {
        val videoId = item.track.videoId
        val outcome = previewOutcomeOf(watchedSeconds)
        if (!shouldReportView(reported[videoId], outcome)) {
            return
        }
        reported[videoId] = outcome
        // The screen is usually gone by the time this finishes, so it must not depend on the ViewModel's scope.
        applicationScope.launch {
            try {
                core.recordDiscoverView(item.track, item.item.source, watchedSeconds)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Log.w(LOG_TAG, "recording the view of $videoId failed", error)
            }
        }
    }

    // Actions

    /** Tap on the page: pauses the preview, or plays it again (which takes the speakers from the queue). */
    fun togglePlayback() {
        if (previewPlayer.playback.value.isPlaying) {
            previewPlayer.pause()
            return
        }
        resumeQueueOnLeave = resumeQueueOnLeave || playerController.pauseIfPlaying()
        previewPlayer.resume()
    }

    /** The app went to the background or the screen turned off. */
    fun pauseForBackground() {
        wasPlayingInBackground = previewPlayer.playback.value.isPlaying
        previewPlayer.pause()
    }

    /** The app came back: a preview that was playing when it left plays on. */
    fun resumeAfterBackground() {
        if (!wasPlayingInBackground) {
            return
        }
        wasPlayingInBackground = false
        previewPlayer.resume()
    }

    fun moreOfThis(track: Track) {
        feedbackState.give(track, Feedback.More)
    }

    /** "Less like this" and on to the next song. */
    fun lessLikeThis(track: Track) {
        feedbackState.give(track, Feedback.Less)
        mutableAdvanceRequests.tryEmit(Unit)
    }

    /** Puts the song in the queue and plays it in full; the queue's own song is not resumed afterwards. */
    fun playFullSong(track: Track) {
        previewPlayer.pause()
        resumeQueueOnLeave = false
        playerController.playNow(track, FULL_SONG_CONTEXT)
    }

    override fun onCleared() {
        leave()
        super.onCleared()
    }
}
