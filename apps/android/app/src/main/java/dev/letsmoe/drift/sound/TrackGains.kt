package dev.letsmoe.drift.sound

import dev.letsmoe.drift.core.DriftCore

private const val REMEMBERED_TRACKS = 64

/**
 * The loudness gain of the songs the player has met lately, in decibels. A song's gain comes from
 * the core; the player needs it before the song starts and again when a crossfade plays the ending
 * song on a second player, so the answers are kept here.
 */
class TrackGains(private val core: DriftCore) {
    private val gains = object : LinkedHashMap<String, Double>(REMEMBERED_TRACKS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Double>): Boolean = size > REMEMBERED_TRACKS
    }

    /** The gain of [videoId] when it is already known, otherwise null. */
    fun cached(videoId: String): Double? = synchronized(gains) { gains[videoId] }

    /** The gain of [videoId]; 0 when the core has no measurement or cannot be asked. */
    suspend fun get(videoId: String): Double {
        val known = cached(videoId)
        if (known != null) {
            return known
        }
        val gain = lookUp(videoId)
        synchronized(gains) { gains[videoId] = gain }
        return gain
    }

    private suspend fun lookUp(videoId: String): Double {
        try {
            return core.trackGain(videoId)
        } catch (error: Exception) {
            // Evening out volume is a convenience; play the song as it is instead.
            return 0.0
        }
    }
}
