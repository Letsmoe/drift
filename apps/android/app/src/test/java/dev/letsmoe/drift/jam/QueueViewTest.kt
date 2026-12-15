package dev.letsmoe.drift.jam

import dev.letsmoe.drift.core.model.JamParty
import dev.letsmoe.drift.core.model.JamRole
import dev.letsmoe.drift.core.model.JamState
import dev.letsmoe.drift.core.model.JamStatus
import dev.letsmoe.drift.core.model.QueueEntry
import dev.letsmoe.drift.core.model.QueueState
import dev.letsmoe.drift.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueViewTest {
    private fun entry(id: Long, videoId: String) = QueueEntry(id = id, track = Track(videoId = videoId))

    private val ownQueue = QueueState(entries = listOf(entry(1, "mine")), index = 0)

    private val hostQueue = QueueState(
        entries = listOf(entry(1, "before"), entry(2, "party"), entry(3, "after")),
        index = 1,
    )

    private fun inJam(role: JamRole, partyEnabled: Boolean, queue: QueueState? = hostQueue) = JamState(
        role = role,
        status = JamStatus.Connected,
        queue = queue,
        party = JamParty(enabled = partyEnabled),
    )

    @Test
    fun outsideAJamTheOwnQueueIsShownAndEditable() {
        val view = queueViewOf(ownQueue, JamState.Idle)

        assertEquals(ownQueue, view.state)
        assertFalse(view.isHostQueue)
    }

    @Test
    fun aGuestInThePartySeesTheHostsQueueReadOnly() {
        val view = queueViewOf(ownQueue, inJam(JamRole.Guest, partyEnabled = true))

        assertEquals(hostQueue, view.state)
        assertTrue(view.isHostQueue)
    }

    @Test
    fun aGuestInTheOrdinaryJamKeepsItsOwnQueue() {
        val view = queueViewOf(ownQueue, inJam(JamRole.Guest, partyEnabled = false))

        assertEquals(ownQueue, view.state)
        assertFalse(view.isHostQueue)
    }

    @Test
    fun theHostKeepsItsOwnQueueInTheParty() {
        val view = queueViewOf(ownQueue, inJam(JamRole.Host, partyEnabled = true))

        assertEquals(ownQueue, view.state)
        assertFalse(view.isHostQueue)
    }

    @Test
    fun aPartyGuestWithoutAHostQueueSeesAnEmptyOneNotItsOwn() {
        val view = queueViewOf(ownQueue, inJam(JamRole.Guest, partyEnabled = true, queue = null))

        assertTrue(view.state.entries.isEmpty())
        assertTrue(view.isHostQueue)
    }
}
