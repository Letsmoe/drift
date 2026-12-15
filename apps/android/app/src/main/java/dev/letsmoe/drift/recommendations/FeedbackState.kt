package dev.letsmoe.drift.recommendations

import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.Feedback
import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** How long a verdict waits before the screen reacts, so the menu that sent it closes first. */
const val DISMISS_DELAY_MS = 220L

/**
 * "More of this" and "Less like this" on tracks. Screens read [given] to show a verdict that
 * was already made, [dismissedVideoIds] to take tracks off the screen after a "less", and
 * [morePulses] to acknowledge a "more".
 */
class FeedbackState(
    private val core: DriftCore,
    private val scope: CoroutineScope,
) {
    private val mutableGiven = MutableStateFlow<Map<String, Feedback>>(emptyMap())
    private val requestedVideoIds = mutableSetOf<String>()

    /** Verdicts looked up or given so far; a track without one is absent. */
    val given: StateFlow<Map<String, Feedback>> = mutableGiven.asStateFlow()

    private val mutableDismissedVideoIds = MutableStateFlow<Set<String>>(emptySet())

    /** Tracks the user said "less like this" about since the app started. */
    val dismissedVideoIds: StateFlow<Set<String>> = mutableDismissedVideoIds.asStateFlow()

    private val mutableMorePulses = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** Emits the video ID of a track each time the user says "more of this" about it. */
    val morePulses: SharedFlow<String> = mutableMorePulses.asSharedFlow()

    private val mutableErrorMessage = MutableStateFlow("")
    val errorMessage: StateFlow<String> = mutableErrorMessage.asStateFlow()

    /** Loads the verdicts of [videoIds] that have not been looked up yet. */
    fun ensure(videoIds: List<String>) {
        val missingIds = videoIds.filter { videoId -> videoId !in requestedVideoIds }.distinct()
        if (missingIds.isEmpty()) {
            return
        }
        requestedVideoIds.addAll(missingIds)
        scope.launch { lookUp(missingIds) }
    }

    private suspend fun lookUp(videoIds: List<String>) {
        try {
            val found = core.recommendationFeedback(videoIds)
            // A verdict given while the lookup was in flight is newer than the lookup.
            val fromLookup = found.mapValues { entry -> entry.value.verdict }.filterKeys { videoId -> videoId !in mutableGiven.value }
            mutableGiven.value = mutableGiven.value + fromLookup
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            requestedVideoIds.removeAll(videoIds.toSet())
            mutableErrorMessage.value = error.message ?: error.javaClass.simpleName
        }
    }

    /** Records [feedback] on [track]. The verdict shows at once and rolls back when the core rejects it. */
    fun give(track: Track, feedback: Feedback, kind: ItemKind = ItemKind.Song) {
        val previous = mutableGiven.value[track.videoId]
        mutableGiven.value = mutableGiven.value + (track.videoId to feedback)
        requestedVideoIds.add(track.videoId)
        scope.launch {
            try {
                core.setRecommendationFeedback(track, kind, feedback)
                acknowledge(track.videoId, feedback)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                restore(track.videoId, previous)
                mutableErrorMessage.value = error.message ?: error.javaClass.simpleName
            }
        }
    }

    private suspend fun acknowledge(videoId: String, feedback: Feedback) {
        if (feedback == Feedback.None) {
            return
        }
        delay(DISMISS_DELAY_MS)
        if (feedback == Feedback.More) {
            mutableMorePulses.emit(videoId)
            return
        }
        mutableDismissedVideoIds.value = mutableDismissedVideoIds.value + videoId
    }

    private fun restore(videoId: String, previous: Feedback?) {
        if (previous == null) {
            mutableGiven.value = mutableGiven.value - videoId
            return
        }
        mutableGiven.value = mutableGiven.value + (videoId to previous)
    }
}
