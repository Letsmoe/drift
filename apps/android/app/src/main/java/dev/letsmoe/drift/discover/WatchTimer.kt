package dev.letsmoe.drift.discover

/**
 * Adds up how long a preview was actually heard: only the time spent playing counts, so pausing
 * (or a screen in the background) does not make a skip look like a listen. Times come from the
 * caller's monotonic clock, which keeps this free of Android types.
 */
class WatchTimer {
    private var accumulatedMs = 0L
    private var playingSinceMs: Long? = null

    val isPlaying: Boolean
        get() = playingSinceMs != null

    fun start(nowMs: Long) {
        if (playingSinceMs == null) {
            playingSinceMs = nowMs
        }
    }

    fun pause(nowMs: Long) {
        val since = playingSinceMs
        if (since == null) {
            return
        }
        accumulatedMs += (nowMs - since).coerceAtLeast(0)
        playingSinceMs = null
    }

    fun watchedMs(nowMs: Long): Long {
        val since = playingSinceMs
        if (since == null) {
            return accumulatedMs
        }
        return accumulatedMs + (nowMs - since).coerceAtLeast(0)
    }

    fun watchedSeconds(nowMs: Long): Double = watchedMs(nowMs) / MILLIS_PER_SECOND_DOUBLE

    private companion object {
        const val MILLIS_PER_SECOND_DOUBLE = 1000.0
    }
}
