package dev.letsmoe.drift.library

import dev.letsmoe.drift.core.model.PlaylistEntry
import dev.letsmoe.drift.core.model.Track

/** A song taken out of a playlist, with the position it had, so undoing the removal can put it back there. */
data class RemovedTrack(val track: Track, val position: Int)

/** Which entries a removal takes out and where they were; pure, so it can be tested. */
object RemovedTracks {
    /** The entries of [entries] whose song is in [videoIds], with their positions in the list. */
    fun taking(entries: List<PlaylistEntry>, videoIds: Set<String>): List<RemovedTrack> {
        val removed = mutableListOf<RemovedTrack>()
        entries.forEachIndexed { position, entry ->
            if (entry.track.videoId in videoIds) {
                removed.add(RemovedTrack(entry.track, position))
            }
        }
        return removed
    }

    /**
     * The order to put [removed] back in: by position, lowest first, so every insert lands where its
     * entry used to be even when several were removed. Songs the playlist holds again are left out.
     */
    fun toRestore(removed: List<RemovedTrack>, holdsAgain: (Track) -> Boolean): List<RemovedTrack> =
        removed
            .sortedBy { removedTrack -> removedTrack.position }
            .filter { removedTrack -> !holdsAgain(removedTrack.track) }
}
