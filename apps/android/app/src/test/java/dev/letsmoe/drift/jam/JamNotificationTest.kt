package dev.letsmoe.drift.jam

import dev.letsmoe.drift.core.model.JamMember
import dev.letsmoe.drift.core.model.JamRole
import dev.letsmoe.drift.core.model.JamState
import dev.letsmoe.drift.core.model.JamStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val HostMember = JamMember(id = "h", name = "Alex", host = true, online = true)

private fun guest(id: String, name: String, online: Boolean = true) = JamMember(id = id, name = name, online = online)

private fun hostingState(guests: List<JamMember> = emptyList(), requests: List<JamMember> = emptyList()) = JamState(
    role = JamRole.Host,
    status = JamStatus.Open,
    self = HostMember,
    members = listOf(HostMember) + guests,
    requests = requests,
)

private fun guestState(status: JamStatus) = JamState(
    role = JamRole.Guest,
    status = status,
    self = guest("m", "Mia"),
    members = listOf(HostMember, guest("m", "Mia")),
)

class JamNotificationTest {
    @Test
    fun aHostWithoutGuestsHostsAJam() {
        val content = jamNotificationContent(hostingState())

        assertEquals("Hosting a jam", content.title)
        assertEquals("End", content.closeActionLabel)
        assertNull(content.letInRequestId)
    }

    @Test
    fun aHostCountsItsOnlineGuests() {
        val one = jamNotificationContent(hostingState(guests = listOf(guest("a", "Mia"))))
        val three = jamNotificationContent(
            hostingState(guests = listOf(guest("a", "Mia"), guest("b", "Joe"), guest("c", "Kim"), guest("d", "Off", online = false))),
        )

        assertEquals("Hosting a jam · 1 guest", one.title)
        assertEquals("Hosting a jam · 3 guests", three.title)
    }

    @Test
    fun aSingleWaitingGuestCanBeLetInFromTheNotification() {
        val content = jamNotificationContent(hostingState(requests = listOf(guest("r1", "Mia"))))

        assertEquals("Mia wants to join", content.text)
        assertEquals("r1", content.letInRequestId)
        assertEquals("Mia", content.letInName)
    }

    @Test
    fun severalWaitingGuestsAreCountedAndLeftToTheApp() {
        val content = jamNotificationContent(hostingState(requests = listOf(guest("r1", "Mia"), guest("r2", "Joe"))))

        assertEquals("2 people want to join", content.text)
        assertNull(content.letInRequestId)
    }

    @Test
    fun aWaitingGuestWithoutANameIsSomeone() {
        val content = jamNotificationContent(hostingState(requests = listOf(guest("r1", " "))))

        assertEquals("Someone wants to join", content.text)
    }

    @Test
    fun aGuestIsInTheHostsJam() {
        val content = jamNotificationContent(guestState(JamStatus.Connected))

        assertEquals("In Alex's jam", content.title)
        assertEquals("Leave", content.closeActionLabel)
        assertNull(content.letInRequestId)
    }

    @Test
    fun aGuestWaitingForTheHostIsJoining() {
        val content = jamNotificationContent(guestState(JamStatus.Awaiting))

        assertEquals("Joining Alex's jam", content.title)
        assertEquals("Waiting for the host to let you in", content.text)
    }

    @Test
    fun aGuestThatLostTheHostStaysInTheJam() {
        val content = jamNotificationContent(guestState(JamStatus.Reconnecting))

        assertEquals("In Alex's jam", content.title)
        assertEquals("Connection lost, trying again", content.text)
    }

    @Test
    fun openJamsNeedTheServiceAndEndedOnesDoNot() {
        assertTrue(hostingState().needsKeepAlive)
        assertTrue(guestState(JamStatus.Connecting).needsKeepAlive)
        assertTrue(guestState(JamStatus.Awaiting).needsKeepAlive)
        assertTrue(guestState(JamStatus.Reconnecting).needsKeepAlive)
        assertFalse(guestState(JamStatus.Closed).needsKeepAlive)
        assertFalse(guestState(JamStatus.Declined).needsKeepAlive)
        assertFalse(guestState(JamStatus.Failed).needsKeepAlive)
        assertFalse(JamState.Idle.needsKeepAlive)
    }
}

private class RecordingKeepAlive : JamKeepAlive {
    val calls = mutableListOf<String>()

    override fun start() {
        calls.add("start")
    }

    override fun stop() {
        calls.add("stop")
    }
}

class JamKeepAliveWatcherTest {
    @Test
    fun theServiceRunsFromTheJamOpeningToItsEnd() {
        val state = MutableStateFlow(JamState.Idle)
        val keepAlive = RecordingKeepAlive()
        JamKeepAliveWatcher(state, keepAlive, CoroutineScope(Dispatchers.Unconfined)).start()

        state.value = hostingState()
        state.value = hostingState(guests = listOf(guest("a", "Mia")))
        state.value = JamState.Idle

        assertEquals(listOf("stop", "start", "stop"), keepAlive.calls)
    }

    @Test
    fun aGuestWhoseJamEndedStopsTheService() {
        val state = MutableStateFlow(guestState(JamStatus.Connected))
        val keepAlive = RecordingKeepAlive()
        JamKeepAliveWatcher(state, keepAlive, CoroutineScope(Dispatchers.Unconfined)).start()

        state.value = guestState(JamStatus.Closed)

        assertEquals(listOf("start", "stop"), keepAlive.calls)
    }
}
