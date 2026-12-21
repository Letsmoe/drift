package dev.letsmoe.drift.playback

import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.QueueEntry
import dev.letsmoe.drift.core.model.QueueState
import dev.letsmoe.drift.core.model.Track

/**
 * Which transitions play gapless: consecutive songs of one album are meant to run into each other,
 * so they get neither a crossfade nor a loading gap. No player types, so it can be unit tested.
 */
object GaplessPlanner {
    /** The entry that plays after the current one, or null when advancing would not land on another entry. */
    fun nextEntry(state: QueueState): QueueEntry? {
        val nextIndex = CrossfadePlanner.nextIndex(state.entries.size, state.index, state.repeat) { position ->
            state.entries[position].isSkipped
        }
        if (nextIndex == null) {
            return null
        }
        return state.entries[nextIndex]
    }

    /** The next entry when it continues the current entry's album, otherwise null. */
    fun nextAlbumEntry(state: QueueState): QueueEntry? {
        val current = state.currentEntry
        val next = nextEntry(state)
        if (current == null || next == null) {
            return null
        }
        if (current.kind != ItemKind.Song || next.kind != ItemKind.Song) {
            return null
        }
        if (!isSameAlbum(current.track, next.track)) {
            return null
        }
        return next
    }

    /**
     * The entry the player should already hold behind the current one: the album's next song, so it
     * buffers ahead and switches without a gap. With data saver on nothing is loaded early, so the
     * next song is only fetched when it starts.
     */
    fun entryToPrepare(state: QueueState, dataSaver: Boolean): QueueEntry? {
        if (dataSaver) {
            return null
        }
        return nextAlbumEntry(state)
    }

    /** Tracks the catalog gave no album for never count as sharing one. */
    fun isSameAlbum(first: Track, second: Track): Boolean {
        val firstAlbumId = first.album?.id
        val secondAlbumId = second.album?.id
        if (firstAlbumId.isNullOrEmpty() || secondAlbumId.isNullOrEmpty()) {
            return false
        }
        return firstAlbumId == secondAlbumId
    }
}
