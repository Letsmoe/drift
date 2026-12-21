package dev.letsmoe.drift.playback

import dev.letsmoe.drift.core.model.RepeatMode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Songs shorter than this many crossfade lengths end without one, so they don't fade most of their length. */
const val MINIMUM_LENGTH_IN_FADES = 3

/** What the planner needs to know about playback at one moment. */
data class CrossfadeSituation(
    val enabled: Boolean,
    val fadeSeconds: Int,
    val positionMs: Long,
    /** Null while the stream has not reported its length. */
    val durationMs: Long?,
    val isPlaying: Boolean,
    val hasNextEntry: Boolean,
    /** The next entry is on the same album, so the songs run into each other without a fade. */
    val continuesAlbum: Boolean = false,
    /** Data saver is on: a crossfade streams the ending song twice and loads the next early, so it is skipped. */
    val dataSaver: Boolean = false,
)

/** The crossfade timing decisions, with no player types so they can be unit tested. */
object CrossfadePlanner {
    /** True when the ending song should hand over to the next one now. */
    fun shouldStart(situation: CrossfadeSituation): Boolean {
        val durationMs = situation.durationMs
        if (!situation.enabled || !situation.isPlaying || !situation.hasNextEntry || durationMs == null) {
            return false
        }
        if (situation.continuesAlbum || situation.dataSaver) {
            return false
        }
        val fadeMs = situation.fadeSeconds * 1000L
        if (durationMs < fadeMs * MINIMUM_LENGTH_IN_FADES) {
            return false
        }
        val remainingMs = durationMs - situation.positionMs
        return remainingMs <= fadeMs
    }

    /**
     * Whether advancing the queue lands on a different entry. Repeat one replays the song, and a
     * single-entry queue on repeat all would load the same entry again, so neither crossfades.
     */
    fun hasNextEntry(entryCount: Int, index: Int, repeat: RepeatMode, isHidden: (Int) -> Boolean = { false }): Boolean =
        nextIndex(entryCount, index, repeat, isHidden) != null

    /**
     * The queue index advancing lands on, or null when it stays. Like the core's queue it steps
     * over skipped entries, hidden or unavailable (as told by [isHidden], by index) and, on repeat all, wraps around.
     */
    fun nextIndex(entryCount: Int, index: Int, repeat: RepeatMode, isHidden: (Int) -> Boolean = { false }): Int? {
        if (repeat == RepeatMode.One || entryCount < 2 || index < 0) {
            return null
        }
        val after = (index + 1 until entryCount).firstOrNull { position -> !isHidden(position) }
        if (after != null) {
            return after
        }
        if (repeat == RepeatMode.All) {
            return (0 until index).firstOrNull { position -> !isHidden(position) }
        }
        return null
    }

    /** How far the fade has come, from 0 to 1. */
    fun progress(elapsedMs: Long, fadeMs: Long): Float {
        if (fadeMs <= 0) {
            return 1f
        }
        return (elapsedMs.toFloat() / fadeMs).coerceIn(0f, 1f)
    }

    // Equal-power curves keep the loudness even while both songs play.
    fun incomingVolume(progress: Float): Float = sin(progress.coerceIn(0f, 1f) * PI.toFloat() / 2)

    fun outgoingVolume(progress: Float): Float = cos(progress.coerceIn(0f, 1f) * PI.toFloat() / 2)
}
