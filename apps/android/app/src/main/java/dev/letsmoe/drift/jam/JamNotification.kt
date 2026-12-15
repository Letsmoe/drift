package dev.letsmoe.drift.jam

import dev.letsmoe.drift.core.model.JamState
import dev.letsmoe.drift.core.model.JamStatus

/** The pure part of the jam's foreground service: when it runs and what its notification says. */

/**
 * Whether the process has to stay alive for this jam: a host while it hosts, a guest until the jam
 * is over for it. A guest that was declined or whose jam ended has nothing left to keep.
 */
val JamState.needsKeepAlive: Boolean
    get() = isActive && !hasEnded

/** What the ongoing notification of an open jam shows. */
data class JamNotificationContent(
    val title: String,
    val text: String,
    /** The guest the "Let in" action admits; set when exactly one guest waits for the host. */
    val letInRequestId: String?,
    /** The guest's name next to [letInRequestId], for the action's label. */
    val letInName: String,
    /** "End" for a host, "Leave" for a guest. */
    val closeActionLabel: String,
)

fun jamNotificationContent(state: JamState): JamNotificationContent {
    if (state.isHosting) {
        return hostNotificationContent(state)
    }
    return guestNotificationContent(state)
}

private fun hostNotificationContent(state: JamState): JamNotificationContent {
    val waiting = state.requests
    val singleRequest = waiting.singleOrNull()
    return JamNotificationContent(
        title = hostTitle(state.onlineGuestCount),
        text = hostText(state),
        letInRequestId = singleRequest?.id,
        letInName = singleRequest?.name.orEmpty(),
        closeActionLabel = "End",
    )
}

private fun hostTitle(onlineGuests: Int): String {
    if (onlineGuests == 0) {
        return "Hosting a jam"
    }
    if (onlineGuests == 1) {
        return "Hosting a jam · 1 guest"
    }
    return "Hosting a jam · $onlineGuests guests"
}

private fun hostText(state: JamState): String {
    val waiting = state.requests
    if (waiting.isEmpty()) {
        return "Tap to open the jam"
    }
    if (waiting.size == 1) {
        return waitingName(waiting.first().name) + " wants to join"
    }
    return "${waiting.size} people want to join"
}

private fun waitingName(name: String): String {
    if (name.isBlank()) {
        return "Someone"
    }
    return name
}

private fun guestNotificationContent(state: JamState): JamNotificationContent {
    val label = connectionLabel(state)
    return JamNotificationContent(
        title = guestTitle(state),
        text = guestText(state, label.detail),
        letInRequestId = null,
        letInName = "",
        closeActionLabel = "Leave",
    )
}

private fun guestTitle(state: JamState): String {
    val hostName = hostNameOf(state)
    if (state.status == JamStatus.Connected || state.status == JamStatus.Reconnecting) {
        return joinedTitle(hostName)
    }
    if (hostName.isEmpty()) {
        return "Joining a jam"
    }
    return "Joining $hostName's jam"
}

private fun joinedTitle(hostName: String): String {
    if (hostName.isEmpty()) {
        return "In a jam"
    }
    return "In $hostName's jam"
}

private fun guestText(state: JamState, connectionDetail: String): String {
    return when (state.status) {
        JamStatus.Awaiting -> "Waiting for the host to let you in"
        JamStatus.Reconnecting -> "Connection lost, trying again"
        JamStatus.Connected -> "Tap to open the jam"
        else -> connectionDetail
    }
}
