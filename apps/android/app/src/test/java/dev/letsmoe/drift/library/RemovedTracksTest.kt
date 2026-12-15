package dev.letsmoe.drift.library

import dev.letsmoe.drift.core.model.PlaylistEntry
import dev.letsmoe.drift.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemovedTracksTest {
    private val entries = listOf("a", "b", "c", "b", "d").mapIndexed { index, videoId ->
        PlaylistEntry(id = index.toLong(), track = Track(videoId = videoId))
    }

    @Test
    fun remembersEveryPositionOfARemovedSong() {
        val removed = RemovedTracks.taking(entries, setOf("b"))
        assertEquals(listOf(1, 3), removed.map { removedTrack -> removedTrack.position })
    }

    @Test
    fun takesNothingForASongThePlaylistDoesNotHold() {
        assertTrue(RemovedTracks.taking(entries, setOf("z")).isEmpty())
    }

    @Test
    fun restoresLowestPositionFirstSoEachInsertLandsWhereItWas() {
        val removed = listOf(RemovedTrack(Track("d"), 4), RemovedTrack(Track("b"), 1))
        val order = RemovedTracks.toRestore(removed) { false }
        assertEquals(listOf(1, 4), order.map { removedTrack -> removedTrack.position })
    }

    @Test
    fun leavesOutSongsThePlaylistHoldsAgain() {
        val removed = listOf(RemovedTrack(Track("a"), 0), RemovedTrack(Track("b"), 1))
        val order = RemovedTracks.toRestore(removed) { track -> track.videoId == "a" }
        assertEquals(listOf("b"), order.map { removedTrack -> removedTrack.track.videoId })
    }
}
