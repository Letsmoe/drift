package dev.letsmoe.drift.unavailable

import dev.letsmoe.drift.core.DriftJson
import dev.letsmoe.drift.core.model.Item
import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.QueueState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnavailableStateTest {
    private fun stateReading(videoIds: List<String>, onListen: ((List<String>) -> Unit) -> Unit = {}) =
        UnavailableState(
            readVideoIds = { videoIds },
            listenForChanges = onListen,
            scope = CoroutineScope(Job() + Dispatchers.Unconfined),
        )

    @Test
    fun startsWithTheSetTheCoreKnows() {
        val state = stateReading(listOf("a", "b"))
        state.start()
        assertEquals(setOf("a", "b"), state.videoIds.value)
    }

    @Test
    fun followsChangesTheCoreAnnounces() {
        var announce: (List<String>) -> Unit = {}
        val state = stateReading(listOf("a"), onListen = { listener -> announce = listener })
        state.start()

        announce(listOf("a", "c"))
        assertEquals(setOf("a", "c"), state.videoIds.value)

        announce(emptyList())
        assertTrue(state.videoIds.value.isEmpty())
    }

    @Test
    fun aFailedReadMarksNothing() = runBlocking {
        val state = UnavailableState(
            readVideoIds = { error("core not ready") },
            listenForChanges = {},
            scope = CoroutineScope(Job() + Dispatchers.Unconfined),
        )
        state.start()
        assertTrue(state.videoIds.value.isEmpty())
    }

    @Test
    fun onlySongsAreMarkedNotEpisodesOrAlbums() {
        val locked = setOf("x")
        assertTrue(Item(kind = ItemKind.Song, id = "x").isUnavailableIn(locked))
        assertFalse(Item(kind = ItemKind.Episode, id = "x").isUnavailableIn(locked))
        assertFalse(Item(kind = ItemKind.Album, id = "x").isUnavailableIn(locked))
        assertFalse(Item(kind = ItemKind.Song, id = "y").isUnavailableIn(locked))
    }

    @Test
    fun theQueueStateCarriesTheUnavailableFlagOfTheCore() {
        val json = """{"entries":[{"id":1,"track":{"videoId":"a"},"kind":"song"},{"id":2,"track":{"videoId":"b"},"kind":"song","unavailable":true}],"index":0}"""
        val state = DriftJson.decodeFromString<QueueState>(json)

        assertFalse(state.entries[0].unavailable)
        assertTrue(state.entries[1].unavailable)
        assertTrue(state.entries[1].isSkipped)
        assertFalse(state.entries[0].isSkipped)
    }
}
