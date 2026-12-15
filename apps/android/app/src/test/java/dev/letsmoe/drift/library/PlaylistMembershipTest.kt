package dev.letsmoe.drift.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistMembershipTest {
    private val membership = PlaylistMembership(
        mapOf(
            "road-trip" to setOf("a", "b"),
            "focus" to setOf("c"),
        ),
    )

    @Test
    fun knowsWhichPlaylistHoldsASong() {
        assertTrue(membership.contains("road-trip", "a"))
        assertFalse(membership.contains("road-trip", "c"))
        assertFalse(membership.contains("unknown", "a"))
    }

    @Test
    fun reportsASongInAnyPlaylist() {
        assertTrue(membership.isInAnyPlaylist("c"))
        assertFalse(membership.isInAnyPlaylist("z"))
    }

    @Test
    fun listsWhatIsMissingWithoutRepeats() {
        assertEquals(listOf("c", "d"), membership.missingFrom("road-trip", listOf("a", "c", "d", "c")))
    }

    @Test
    fun containsAllNeedsAtLeastOneSong() {
        assertTrue(membership.containsAll("road-trip", listOf("a", "b")))
        assertFalse(membership.containsAll("road-trip", listOf("a", "c")))
        assertFalse(membership.containsAll("road-trip", emptyList()))
    }

    @Test
    fun addingAndRemovingLeavesTheOriginalAlone() {
        val grown = membership.withAdded("focus", listOf("d"))
        assertTrue(grown.contains("focus", "d"))
        assertFalse(membership.contains("focus", "d"))

        val shrunk = grown.withRemoved("focus", listOf("c", "d"))
        assertFalse(shrunk.isInAnyPlaylist("c"))
        assertTrue(shrunk.contains("road-trip", "a"))
    }

    @Test
    fun addingToAPlaylistWithoutEntriesCreatesIt() {
        val grown = membership.withAdded("new", listOf("a"))
        assertTrue(grown.contains("new", "a"))
    }

    @Test
    fun deletingAPlaylistForgetsItsSongs() {
        val shrunk = membership.withoutPlaylist("road-trip")
        assertFalse(shrunk.isInAnyPlaylist("a"))
        assertTrue(shrunk.isInAnyPlaylist("c"))
    }
}
