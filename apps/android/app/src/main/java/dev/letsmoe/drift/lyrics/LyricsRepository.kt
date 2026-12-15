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
 * Fetches lyrics through [fetch] and remembers the answer for the most recent track, so reopening
 * the view or flipping back to a track costs nothing. Failures are never remembered.
 */
class LyricsRepository(private val fetch: suspend (Track, Boolean) -> Lyrics?) {
    private var cachedKey: String? = null
    private var cachedState: LyricsState? = null

    /** The remembered answer for [track], or null when it has to be fetched. */
    fun cached(track: Track, allowLrclib: Boolean): LyricsState? {
        if (cachedKey != keyFor(track, allowLrclib)) {
            return null
        }
        return cachedState
    }

    suspend fun load(track: Track, allowLrclib: Boolean): LyricsState {
        val remembered = cached(track, allowLrclib)
        if (remembered != null) {
            return remembered
        }
        val state = fetchState(track, allowLrclib)
        if (state != LyricsState.Failed) {
            cachedKey = keyFor(track, allowLrclib)
            cachedState = state
        }
        return state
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
}
