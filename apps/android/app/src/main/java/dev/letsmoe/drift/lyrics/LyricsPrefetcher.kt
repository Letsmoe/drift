package dev.letsmoe.drift.lyrics

import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.QueueState
import dev.letsmoe.drift.core.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * The songs whose lyrics are worth having ready: the playing one and the next one that will play.
 * A hidden or unavailable entry is stepped over by the queue, and an episode has no lyrics. With
 * data saver on only the playing song counts: the next one is read when it starts, if its lyrics
 * are opened.
 */
fun tracksToPrefetch(state: QueueState, dataSaver: Boolean = false): List<Track> {
    var nextEntry = state.upcomingEntries.firstOrNull { entry -> !entry.isSkipped }
    if (dataSaver) {
        nextEntry = null
    }
    return listOfNotNull(state.currentEntry, nextEntry)
        .filter { entry -> entry.kind == ItemKind.Song }
        .map { entry -> entry.track }
        .distinctBy { track -> track.videoId }
}

/**
 * Reads the lyrics of the next queue entry ahead of time, so the lyrics view opens with them
 * already there. Everything goes through the [repository], hence through the core's cache, which
 * also puts them where offline playback finds them. A skip cancels the lookups of the old queue.
 */
class LyricsPrefetcher(
    private val queue: Flow<QueueState>,
    private val allowLrclib: StateFlow<Boolean>,
    private val dataSaver: StateFlow<Boolean>,
    private val repository: LyricsRepository,
    private val scope: CoroutineScope,
) {
    fun start() {
        scope.launch {
            combine(queue, allowLrclib, dataSaver) { state, allowed, saving ->
                PrefetchPlan(tracksToPrefetch(state, saving), allowed)
            }
                .distinctUntilChanged { before, after -> before.sameWorkAs(after) }
                .collectLatest { plan -> prefetch(plan) }
        }
    }

    private suspend fun prefetch(plan: PrefetchPlan) {
        for (track in plan.tracks) {
            repository.prefetch(track, plan.allowLrclib)
        }
    }

    private class PrefetchPlan(val tracks: List<Track>, val allowLrclib: Boolean) {
        // A queue change that leaves both songs alone must not start the lookups over.
        fun sameWorkAs(other: PrefetchPlan): Boolean =
            allowLrclib == other.allowLrclib &&
                tracks.map { track -> track.videoId } == other.tracks.map { track -> track.videoId }
    }
}
