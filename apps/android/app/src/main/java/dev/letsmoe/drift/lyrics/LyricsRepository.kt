package dev.letsmoe.drift.lyrics

import dev.letsmoe.drift.core.model.Lyrics
import dev.letsmoe.drift.core.model.Track
import kotlin.coroutines.cancellation.CancellationException

/** What the lyrics view shows for the playing track. */
sealed interface LyricsState {
    data object Loading : LyricsState

    data class Found(val lyrics: Lyrics) : LyricsState

    /** No source has lyrics for this track. */
    data object Missing : LyricsState

    /** The lookup itself failed, most likely because the device is offline. */
    data object Failed : LyricsState
}

/**
 * Fetches lyrics through [fetch] and keeps the answers for the last few tracks in memory, so the
 * view can open with them on the first frame, also for a track whose lyrics were prefetched. The
 * core keeps them for good (and for downloaded tracks offline); this only saves the round trip.
 * Failures are never remembered.
 */
class LyricsRepository(
    private val capacity: Int = REMEMBERED_TRACKS,
    private val fetch: suspend (Track, Boolean) -> Lyrics?,
) {
    // Least recently used first; every access happens under the lock of this map.
    private val remembered = LinkedHashMap<String, LyricsState>()

    /** The remembered answer for [track], or null when it has to be fetched. */
    fun cached(track: Track, allowLrclib: Boolean): LyricsState? {
        val key = keyFor(track, allowLrclib)
        synchronized(remembered) {
            val state = remembered.remove(key)
            if (state == null) {
                return null
            }
            remembered[key] = state
            return state
        }
    }

    suspend fun load(track: Track, allowLrclib: Boolean): LyricsState {
        val known = cached(track, allowLrclib)
        if (known != null) {
            return known
        }
        val state = fetchState(track, allowLrclib)
        if (state != LyricsState.Failed) {
            remember(keyFor(track, allowLrclib), state)
        }
        return state
    }

    /** Looks [track]'s lyrics up ahead of time; the answer is only kept, never reported. */
    suspend fun prefetch(track: Track, allowLrclib: Boolean) {
        load(track, allowLrclib)
    }

    private fun remember(key: String, state: LyricsState) {
        synchronized(remembered) {
            remembered.remove(key)
            remembered[key] = state
            while (remembered.size > capacity) {
                remembered.remove(remembered.keys.first())
            }
        }
    }

    private suspend fun fetchState(track: Track, allowLrclib: Boolean): LyricsState {
        try {
            val lyrics = fetch(track, allowLrclib)
            if (lyrics == null || lyrics.lines.isEmpty()) {
                return LyricsState.Missing
            }
            return LyricsState.Found(lyrics)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Exception) {
            return LyricsState.Failed
        }
    }

    private fun keyFor(track: Track, allowLrclib: Boolean): String = "${track.videoId}:$allowLrclib"

    private companion object {
        // The playing track, the next one, and a few to flip back to.
        const val REMEMBERED_TRACKS = 8
    }
}
