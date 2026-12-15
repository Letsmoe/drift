package dev.letsmoe.drift.jam

import dev.letsmoe.drift.core.model.JamMember
import dev.letsmoe.drift.core.model.JamPendingAdd
import dev.letsmoe.drift.core.model.JamRole
import dev.letsmoe.drift.core.model.JamState
import dev.letsmoe.drift.core.model.JamStatus
import dev.letsmoe.drift.core.model.QueueEntry
import dev.letsmoe.drift.core.model.QueueState
import dev.letsmoe.drift.core.model.Track

/** The pure part of the jam screens: what to show for a [JamState]. */

private const val HUE_COUNT = 360
private const val UNKNOWN_INITIAL = "?"
private const val AUTOPLAY_LABEL = "Autoplay"
private const val INVITE_PREFIX = "drift-jam://"

val JamState.isActive: Boolean
    get() = role != JamRole.None

val JamState.isHosting: Boolean
    get() = role == JamRole.Host

val JamState.isGuest: Boolean
    get() = role == JamRole.Guest

/** A guest whose jam is over, one way or another; its screen offers a way out instead of a queue. */
val JamState.hasEnded: Boolean
    get() = isGuest && status in setOf(JamStatus.Declined, JamStatus.Closed, JamStatus.Failed)

/** Whether adding songs makes sense: hosts always, guests until the jam ended. */
val JamState.canAddSongs: Boolean
    get() = isHosting || (isGuest && !hasEnded)

/** The guests the host can see, without the host itself. */
val JamState.guests: List<JamMember>
    get() = members.filter { member -> !member.host }

val JamState.onlineGuestCount: Int
    get() = guests.count { member -> member.online }

fun hostNameOf(state: JamState): String {
    val host = state.members.firstOrNull { member -> member.host }
    if (host != null) {
        return host.name
    }
    if (state.isHosting) {
        return state.self.name
    }
    return ""
}

/** The letter in a person's avatar: their first letter or emoji, upper case. */
fun avatarInitial(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) {
        return UNKNOWN_INITIAL
    }
    val firstCodePoint = trimmed.codePointAt(0)
    return String(Character.toChars(firstCodePoint)).uppercase()
}

/** A stable hue (degrees) for a person's avatar, so the same name always has the same colour. */
fun avatarHue(name: String): Float {
    val hash = name.trim().lowercase().fold(0) { total, character -> total * 31 + character.code }
    return Math.floorMod(hash, HUE_COUNT).toFloat()
}

/**
 * Who a queue entry is credited to: its guest, "Autoplay" for what the queue added by itself, and the
 * host for everything else. Outside a jam entries carry no one.
 */
fun addedByLabel(entry: QueueEntry, hostName: String): String {
    if (entry.addedBy.isNotEmpty()) {
        return entry.addedBy
    }
    if (entry.autoplay) {
        return AUTOPLAY_LABEL
    }
    return hostName
}

/** One row of the guest's view of the shared queue. */
data class JamQueueRow(
    /** Stable across updates, so rows animate in place instead of being rebuilt. */
    val key: String,
    val track: Track,
    val addedBy: String,
    val isCurrent: Boolean,
    /** Queued by this device and not yet confirmed by the host. */
    val isPending: Boolean,
)

/** What the guest sees: the host's current and upcoming songs, then the user's own adds still waiting. */
fun guestQueueRows(state: JamState): List<JamQueueRow> =
    queueRows(state.queue, hostNameOf(state), state.pending, state.self.name)

/** The current and upcoming entries of [queue] as rows, then [pending] adds credited to [selfName]. */
fun queueRows(queue: QueueState?, hostName: String, pending: List<JamPendingAdd>, selfName: String): List<JamQueueRow> {
    val rows = mutableListOf<JamQueueRow>()
    if (queue != null && queue.index >= 0) {
        val visible = queue.entries.drop(queue.index)
        for ((position, entry) in visible.withIndex()) {
            rows.add(
                JamQueueRow(
                    key = "entry-${entry.id}",
                    track = entry.track,
                    addedBy = addedByLabel(entry, hostName),
                    isCurrent = position == 0,
                    isPending = false,
                ),
            )
        }
    }
    for (waiting in pending) {
        rows.add(
            JamQueueRow(
                key = "pending-${waiting.requestId}",
                track = waiting.track,
                addedBy = selfName,
                isCurrent = false,
                isPending = true,
            ),
        )
    }
    return rows
}

enum class ConnectionTone { Good, Waiting, Bad }

/** The line a guest's connection banner shows. */
data class ConnectionLabel(val title: String, val detail: String, val tone: ConnectionTone)

fun connectionLabel(state: JamState): ConnectionLabel {
    val hostName = hostNameOf(state)
    return when (state.status) {
        JamStatus.Connected -> ConnectionLabel("Connected", joinedDetail(hostName), ConnectionTone.Good)
        JamStatus.Awaiting -> ConnectionLabel("Waiting for the host", "They will let you in in a moment", ConnectionTone.Waiting)
        JamStatus.Reconnecting -> ConnectionLabel(
            "Connection lost",
            "Songs you add are kept and sent when you are back",
            ConnectionTone.Waiting,
        )
        JamStatus.Declined -> ConnectionLabel("The host did not let you in", "", ConnectionTone.Bad)
        JamStatus.Closed -> ConnectionLabel("The jam ended", "", ConnectionTone.Bad)
        JamStatus.Failed -> ConnectionLabel("Could not join", state.error, ConnectionTone.Bad)
        JamStatus.Connecting, JamStatus.Open, JamStatus.Idle ->
            ConnectionLabel("Connecting", "Looking for the host", ConnectionTone.Waiting)
    }
}

private fun joinedDetail(hostName: String): String {
    if (hostName.isEmpty()) {
        return "In the jam"
    }
    return "In $hostName's jam"
}

/** The Library row's second line. */
fun libraryEntrySubtitle(state: JamState): String {
    if (state.isHosting) {
        return hostingSubtitle(state)
    }
    if (state.isGuest) {
        return connectionLabel(state).detail.ifEmpty { connectionLabel(state).title }
    }
    return "Share a queue with people nearby"
}

private fun hostingSubtitle(state: JamState): String {
    val waiting = state.requests.size
    if (waiting > 0) {
        return "$waiting waiting to join"
    }
    val online = state.onlineGuestCount
    if (online == 0) {
        return "Hosting, nobody has joined yet"
    }
    if (online == 1) {
        return "Hosting with 1 guest"
    }
    return "Hosting with $online guests"
}

fun libraryEntryTitle(state: JamState): String {
    if (state.isHosting) {
        return "Your jam"
    }
    return "Jam"
}

/** The code inside a `drift-jam://` link, or null for any other link. */
fun inviteCodeOf(link: String): String? {
    val trimmed = link.trim()
    if (!trimmed.startsWith(INVITE_PREFIX, ignoreCase = true)) {
        return null
    }
    return trimmed.substring(INVITE_PREFIX.length)
}

/** Permissions to ask for before using the local network, by Android version. */
fun jamPermissionsFor(sdkInt: Int): List<String> {
    if (sdkInt >= LOCAL_NETWORK_PERMISSION_SDK) {
        return listOf(LOCAL_NETWORK_PERMISSION)
    }
    return emptyList()
}

/** Android 17 asks before an app talks to devices on the local network. */
const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
private const val LOCAL_NETWORK_PERMISSION_SDK = 37

/**
 * The address to announce, from the IPv4 addresses a device holds: a private one, preferring the
 * ones home routers and phone hotspots hand out.
 */
fun pickLocalAddress(candidates: List<String>): String? {
    val privateAddresses = candidates.filter(::isPrivateIpv4)
    val homeNetwork = privateAddresses.firstOrNull { address -> address.startsWith("192.168.") }
    if (homeNetwork != null) {
        return homeNetwork
    }
    return privateAddresses.firstOrNull()
}

private val MobileDataInterfacePrefixes = listOf("rmnet", "ccmni", "v4-", "dummy", "tun", "lo", "ppp", "p2p")

/** Whether a network interface can carry a jam: Wi-Fi, a phone hotspot, USB tethering or ethernet, not mobile data. */
fun isLocalNetworkInterface(name: String): Boolean =
    MobileDataInterfacePrefixes.none { prefix -> name.startsWith(prefix) }

private const val PRIVATE_TWELVE_FIRST = 16
private const val PRIVATE_TWELVE_LAST = 31
private const val IPV4_PARTS = 4

private fun isPrivateIpv4(address: String): Boolean {
    val parts = address.split(".").mapNotNull { part -> part.toIntOrNull() }
    if (parts.size != IPV4_PARTS) {
        return false
    }
    if (parts[0] == 10) {
        return true
    }
    if (parts[0] == 192 && parts[1] == 168) {
        return true
    }
    return parts[0] == 172 && parts[1] in PRIVATE_TWELVE_FIRST..PRIVATE_TWELVE_LAST
}
