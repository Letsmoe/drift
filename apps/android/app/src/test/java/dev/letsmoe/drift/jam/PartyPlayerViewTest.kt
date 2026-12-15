package dev.letsmoe.drift.jam

import dev.letsmoe.drift.core.model.JamParty
import dev.letsmoe.drift.core.model.JamRole
import dev.letsmoe.drift.core.model.JamState
import dev.letsmoe.drift.core.model.JamStatus
import dev.letsmoe.drift.core.model.QueueEntry
import dev.letsmoe.drift.core.model.QueueState
import dev.letsmoe.drift.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyPlayerViewTest {
    private fun entry(id: Long, videoId: String) = QueueEntry(id = id, track = Track(videoId = videoId))

    private val ownQueue = QueueState(entries = listOf(entry(1, "mine")), index = 0, context = "album:own")

    private val hostQueue = QueueState(
        entries = listOf(entry(1, "before"), entry(2, "party"), entry(3, "after")),
        index = 1,
        context = "playlist:party",
    )

    private fun guestInParty(queue: QueueState? = hostQueue, status: JamStatus = JamStatus.Connected) = JamState(
        role = JamRole.Guest,
        status = status,
        queue = queue,
        party = JamParty(enabled = true),
    )

    @Test
    fun outsideAJamTheOwnQueueIsShown() {
        val view = playerViewOf(ownQueue, JamState.Idle, playingVideoId = "mine")

        assertEquals("mine", view.entry?.track?.videoId)
        assertEquals("album:own", view.context)
    }

    @Test
    fun aGuestInTheOrdinaryJamKeepsItsOwnQueue() {
        val ordinaryJam = guestInParty().copy(party = JamParty(enabled = false))

        assertEquals("mine", playerViewOf(ownQueue, ordinaryJam, playingVideoId = "mine").entry?.track?.videoId)
    }

    @Test
    fun theHostKeepsItsOwnQueueInTheParty() {
        val hostInParty = guestInParty().copy(role = JamRole.Host)

        assertEquals("mine", playerViewOf(ownQueue, hostInParty, playingVideoId = "party").entry?.track?.videoId)
    }

    @Test
    fun aGuestInThePartySeesTheHostsSongAndContext() {
        val view = playerViewOf(ownQueue, guestInParty(), playingVideoId = "party")

        assertEquals("party", view.entry?.track?.videoId)
        assertEquals("playlist:party", view.context)
    }

    @Test
    fun aGuestWhoseConnectionDroppedKeepsFollowingTheParty() {
        val view = playerViewOf(ownQueue, guestInParty(status = JamStatus.Reconnecting), playingVideoId = "party")

        assertEquals("party", view.entry?.track?.videoId)
    }

    @Test
    fun beforeThePlayerLoadsAnythingTheHostsCurrentSongIsShown() {
        assertEquals("party", playerViewOf(ownQueue, guestInParty(), playingVideoId = null).entry?.track?.videoId)
        assertEquals("party", playerViewOf(ownQueue, guestInParty(), playingVideoId = "").entry?.track?.videoId)
    }

    @Test
    fun aPlayerAlreadyOnTheNextSongShowsIt() {
        assertEquals("after", playerViewOf(ownQueue, guestInParty(), playingVideoId = "after").entry?.track?.videoId)
    }

    @Test
    fun aPlayerStillOnTheSongBeforeShowsIt() {
        assertEquals("before", playerViewOf(ownQueue, guestInParty(), playingVideoId = "before").entry?.track?.videoId)
    }

    @Test
    fun aSongOfNoQueueFallsBackToTheHostsCurrentSong() {
        assertEquals("party", playerViewOf(ownQueue, guestInParty(), playingVideoId = "stale").entry?.track?.videoId)
    }

    @Test
    fun aGuestWithoutAHostQueueShowsNothingInsteadOfItsOwnSong() {
        val view = playerViewOf(ownQueue, guestInParty(queue = null), playingVideoId = "mine")

        assertNull(view.entry)
        assertTrue(view.context.isEmpty())
    }
}
