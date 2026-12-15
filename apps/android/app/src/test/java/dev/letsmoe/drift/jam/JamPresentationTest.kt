package dev.letsmoe.drift.jam

import dev.letsmoe.drift.core.DriftJson
import dev.letsmoe.drift.core.model.JamMember
import dev.letsmoe.drift.core.model.JamPendingAdd
import dev.letsmoe.drift.core.model.JamRole
import dev.letsmoe.drift.core.model.JamState
import dev.letsmoe.drift.core.model.JamStatus
import dev.letsmoe.drift.core.model.QueueEntry
import dev.letsmoe.drift.core.model.QueueState
import dev.letsmoe.drift.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun track(videoId: String) = Track(videoId = videoId, title = videoId)

private fun entry(id: Long, videoId: String, addedBy: String = "", autoplay: Boolean = false) =
    QueueEntry(id = id, track = track(videoId), addedBy = addedBy, autoplay = autoplay)

private val Host = JamMember(id = "h", name = "Hanna", host = true, online = true)
private val Mia = JamMember(id = "m", name = "Mia", online = true)

private fun guestState(
    status: JamStatus = JamStatus.Connected,
    queue: QueueState? = null,
    pending: List<JamPendingAdd> = emptyList(),
) = JamState(
    role = JamRole.Guest,
    status = status,
    self = Mia,
    members = listOf(Host, Mia),
    queue = queue,
    pending = pending,
)

class JamPresentationTest {
    @Test
    fun anAvatarShowsTheFirstLetterInUpperCase() {
        assertEquals("M", avatarInitial("mia"))
        assertEquals("H", avatarInitial("  Hanna "))
        assertEquals("?", avatarInitial("   "))
    }

    @Test
    fun anAvatarKeepsItsFirstEmojiWhole() {
        assertEquals("🎵", avatarInitial("🎵 Party"))
    }

    @Test
    fun theSameNameAlwaysGetsTheSameHue() {
        assertEquals(avatarHue("Mia"), avatarHue(" mia "), 0f)
        assertTrue(avatarHue("Mia") in 0f..359f)
    }

    @Test
    fun anEntryIsCreditedToItsGuestThenAutoplayThenTheHost() {
        assertEquals("Mia", addedByLabel(entry(1, "a", addedBy = "Mia"), "Hanna"))
        assertEquals("Autoplay", addedByLabel(entry(2, "b", autoplay = true), "Hanna"))
        assertEquals("Hanna", addedByLabel(entry(3, "c"), "Hanna"))
    }

    @Test
    fun theGuestSeesTheCurrentSongThenUpcomingThenItsOwnWaitingAdds() {
        val queue = QueueState(
            entries = listOf(entry(1, "played"), entry(2, "now"), entry(3, "next", addedBy = "Mia")),
            index = 1,
        )
        val state = guestState(queue = queue, pending = listOf(JamPendingAdd("r1", track("waiting"))))

        val rows = guestQueueRows(state)

        assertEquals(listOf("now", "next", "waiting"), rows.map { it.track.videoId })
        assertEquals(listOf(true, false, false), rows.map { it.isCurrent })
        assertEquals(listOf(false, false, true), rows.map { it.isPending })
        assertEquals(listOf("Hanna", "Mia", "Mia"), rows.map { it.addedBy })
    }

    @Test
    fun rowKeysStayTheSameWhenTheQueueMoves() {
        val queue = QueueState(entries = listOf(entry(7, "a"), entry(8, "b")), index = 0)
        val later = QueueState(entries = listOf(entry(7, "a"), entry(8, "b")), index = 1)

        assertEquals("entry-8", guestQueueRows(guestState(queue = queue))[1].key)
        assertEquals("entry-8", guestQueueRows(guestState(queue = later))[0].key)
    }

    @Test
    fun withoutAQueueTheGuestSeesOnlyItsWaitingAdds() {
        val state = guestState(queue = null, pending = listOf(JamPendingAdd("r1", track("a"))))

        assertEquals(listOf("pending-r1"), guestQueueRows(state).map { it.key })
    }

    @Test
    fun theConnectionBannerFollowsTheStatus() {
        assertEquals(ConnectionTone.Good, connectionLabel(guestState(JamStatus.Connected)).tone)
        assertEquals(ConnectionTone.Waiting, connectionLabel(guestState(JamStatus.Awaiting)).tone)
        assertEquals(ConnectionTone.Waiting, connectionLabel(guestState(JamStatus.Reconnecting)).tone)
        assertEquals(ConnectionTone.Bad, connectionLabel(guestState(JamStatus.Declined)).tone)
        assertEquals("In Hanna's jam", connectionLabel(guestState(JamStatus.Connected)).detail)
    }

    @Test
    fun aFailedJoinExplainsWhy() {
        val label = connectionLabel(guestState(JamStatus.Failed).copy(error = "That code does not match this jam."))

        assertEquals("Could not join", label.title)
        assertEquals("That code does not match this jam.", label.detail)
    }

    @Test
    fun aGuestWhoseJamEndedCannotAddSongs() {
        assertTrue(guestState(JamStatus.Connected).canAddSongs)
        assertTrue(guestState(JamStatus.Reconnecting).canAddSongs)
        assertFalse(guestState(JamStatus.Closed).canAddSongs)
        assertFalse(guestState(JamStatus.Declined).canAddSongs)
        assertFalse(JamState.Idle.canAddSongs)
    }

    @Test
    fun theLibraryRowDescribesWhatTheUserIsDoing() {
        assertEquals("Share a queue with people nearby", libraryEntrySubtitle(JamState.Idle))
        val hosting = JamState(role = JamRole.Host, status = JamStatus.Open, self = Host, members = listOf(Host))
        assertEquals("Hosting, nobody has joined yet", libraryEntrySubtitle(hosting))
        assertEquals("Hosting with 1 guest", libraryEntrySubtitle(hosting.copy(members = listOf(Host, Mia))))
        assertEquals("2 waiting to join", libraryEntrySubtitle(hosting.copy(requests = listOf(Mia, Mia))))
    }

    @Test
    fun offlineGuestsDoNotCountAsOnline() {
        val hosting = JamState(role = JamRole.Host, members = listOf(Host, Mia.copy(online = false)))

        assertEquals(0, hosting.onlineGuestCount)
        assertEquals(1, hosting.guests.size)
    }

    @Test
    fun aJamLinkYieldsItsCode() {
        assertEquals("K7QD-9MZA-X2PT-4RHW", inviteCodeOf("drift-jam://K7QD-9MZA-X2PT-4RHW"))
        assertEquals("K7QD", inviteCodeOf("  DRIFT-JAM://K7QD "))
        assertNull(inviteCodeOf("https://example.com/K7QD"))
    }

    @Test
    fun onlyAndroidSeventeenAsksForTheLocalNetwork() {
        assertEquals(emptyList<String>(), jamPermissionsFor(36))
        assertEquals(listOf(LOCAL_NETWORK_PERMISSION), jamPermissionsFor(37))
    }

    @Test
    fun thePrivateAddressWinsAndHomeNetworksComeFirst() {
        assertEquals("192.168.1.20", pickLocalAddress(listOf("10.20.30.4", "192.168.1.20", "8.8.8.8")))
        assertEquals("10.20.30.4", pickLocalAddress(listOf("8.8.8.8", "10.20.30.4")))
        assertEquals("172.16.0.9", pickLocalAddress(listOf("172.16.0.9")))
        assertNull(pickLocalAddress(listOf("172.32.0.1", "100.64.0.1", "8.8.8.8")))
        assertNull(pickLocalAddress(emptyList()))
    }

    @Test
    fun mobileDataInterfacesAreSkipped() {
        assertTrue(isLocalNetworkInterface("wlan0"))
        assertTrue(isLocalNetworkInterface("ap0"))
        assertTrue(isLocalNetworkInterface("eth0"))
        assertFalse(isLocalNetworkInterface("rmnet_data1"))
        assertFalse(isLocalNetworkInterface("lo"))
    }

    @Test
    fun theCoresJamStateDecodes() {
        val json = """
            {"role":"guest","status":"reconnecting","error":"","self":{"id":"m","name":"Mia","host":false,"online":false},
             "members":[{"id":"h","name":"Hanna","host":true,"online":true}],"requests":[],"joinCode":"","qrText":"","address":"",
             "queue":{"entries":[{"id":1,"track":{"videoId":"a"},"kind":"song","autoplay":false,"magic":false,"addedBy":"Mia","played":false}],"index":0,
             "shuffle":false,"magicShuffle":false,"repeat":"off","autoplay":true,"context":""},
             "pending":[{"requestId":"d-1","track":{"videoId":"b"}}],"playback":{"entryId":1,"paused":true,"positionSeconds":12},
             "nearby":[{"id":"drift-1","name":"Hanna","address":"192.168.1.2:4000"}]}
        """.trimIndent()

        val state = DriftJson.decodeFromString<JamState>(json)

        assertEquals(JamRole.Guest, state.role)
        assertEquals(JamStatus.Reconnecting, state.status)
        assertEquals("Mia", state.queue?.entries?.first()?.addedBy)
        assertEquals("d-1", state.pending.first().requestId)
        assertEquals(12.0, state.playback?.positionSeconds ?: 0.0, 0.0)
        assertEquals("drift-1", state.nearby.first().id)
    }

    @Test
    fun anIdleStateWithNoRoleDecodes() {
        val state = DriftJson.decodeFromString<JamState>("""{"role":"","status":"idle","members":[],"nearby":[]}""")

        assertEquals(JamRole.None, state.role)
        assertFalse(state.isActive)
    }
}
