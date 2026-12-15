package dev.letsmoe.drift.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What the user is in a jam. */
@Serializable
enum class JamRole {
    @SerialName("")
    None,

    @SerialName("host")
    Host,

    @SerialName("guest")
    Guest,
}

/** How far a jam got; the core's `jam.Status`. */
@Serializable
enum class JamStatus {
    @SerialName("idle")
    Idle,

    /** A host that accepts guests. */
    @SerialName("open")
    Open,

    @SerialName("connecting")
    Connecting,

    /** A guest the host has to let in first. */
    @SerialName("awaiting")
    Awaiting,

    @SerialName("connected")
    Connected,

    /** A guest that lost the host and keeps trying. */
    @SerialName("reconnecting")
    Reconnecting,

    @SerialName("declined")
    Declined,

    /** The host ended the jam. */
    @SerialName("closed")
    Closed,

    @SerialName("failed")
    Failed,
}

@Serializable
data class JamMember(
    val id: String = "",
    val name: String = "",
    val host: Boolean = false,
    val online: Boolean = false,
    /** How well the phone follows the party speaker; null while it is off. */
    val sync: JamMemberSync? = null,
)

/** A track the user queued that the host has not confirmed yet. */
@Serializable
data class JamPendingAdd(
    val requestId: String,
    val track: Track,
)

@Serializable
data class JamPlayback(
    val entryId: Long = 0,
    val paused: Boolean = false,
    val positionSeconds: Double = 0.0,
)

/** A jam found on the local network. */
@Serializable
data class JamNearby(
    val id: String,
    val name: String = "",
    val address: String = "",
)

/** Everything the jam screens render; the core's `jam.State`. */
@Serializable
data class JamState(
    val role: JamRole = JamRole.None,
    val status: JamStatus = JamStatus.Idle,
    /** Why the jam failed; empty otherwise. */
    val error: String = "",
    val self: JamMember = JamMember(),
    /** The host, the user and the other guests, including those offline for now. */
    val members: List<JamMember> = emptyList(),
    /** Guests waiting for the host to let them in; host only. */
    val requests: List<JamMember> = emptyList(),
    val joinCode: String = "",
    val qrText: String = "",
    val address: String = "",
    /** The shared queue as the host last sent it; guests only. */
    val queue: QueueState? = null,
    /** The user's adds the host has not confirmed; guests only. */
    val pending: List<JamPendingAdd> = emptyList(),
    val playback: JamPlayback? = null,
    val nearby: List<JamNearby> = emptyList(),
    /** The party speaker, in which every phone plays. */
    val party: JamParty = JamParty(),
) {
    companion object {
        val Idle = JamState()
    }
}
