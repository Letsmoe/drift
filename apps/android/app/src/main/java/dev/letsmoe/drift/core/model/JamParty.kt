package dev.letsmoe.drift.core.model

import kotlinx.serialization.Serializable

/** How well one phone follows the party speaker; the core's `jam.MemberSync`. */
@Serializable
data class JamMemberSync(
    val synced: Boolean = false,
    /** The host's clock minus the phone's, in milliseconds. */
    val offsetMillis: Double = 0.0,
    val uncertaintyMillis: Double = 0.0,
    /** How far the phone's audio is from the schedule. */
    val errorMillis: Double = 0.0,
    /** 1 when in sync, down to 0 when far off or not synced. */
    val quality: Double = 0.0,
)

/** This phone's estimate of the host's clock. */
@Serializable
data class JamClockStatus(
    val synced: Boolean = false,
    val offsetMillis: Double = 0.0,
    val uncertaintyMillis: Double = 0.0,
    val skewPartsPerMillion: Double = 0.0,
    val bursts: Int = 0,
)

/** The host's plan: at [atHostNanos] the entry is at [positionSeconds], playing or standing still. */
@Serializable
data class JamPartySchedule(
    val sequence: Long = 0,
    val entryId: Long = 0,
    val videoId: String = "",
    val playing: Boolean = false,
    val positionSeconds: Double = 0.0,
    val atHostNanos: Long = 0,
)

/** A tick test: every phone clicks [count] times, [intervalMillis] apart, from [atHostNanos]. */
@Serializable
data class JamPartyTick(
    val sequence: Long = 0,
    val atHostNanos: Long = 0,
    val count: Int = 0,
    val intervalMillis: Int = 0,
)

/** The party speaker as the jam screens render it; the core's `jam.PartyState`. */
@Serializable
data class JamParty(
    val enabled: Boolean = false,
    val schedule: JamPartySchedule? = null,
    val clock: JamClockStatus = JamClockStatus(),
    val sync: JamMemberSync = JamMemberSync(),
    val actionLeadMillis: Int = 0,
    val entryLeadMillis: Int = 0,
    val outputDelayMillis: Double = 0.0,
    val tick: JamPartyTick? = null,
)

/** What this phone's player does right now; the core's `jam.PartyObservation`. */
@Serializable
data class PartyObservation(
    val entryId: Long = 0,
    val preloadedEntryId: Long = 0,
    val ready: Boolean = false,
    val playing: Boolean = false,
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double = 0.0,
    val held: Boolean = false,
)

@Serializable
data class PartyLoad(
    val entryId: Long = 0,
    val videoId: String = "",
    val startSeconds: Double = 0.0,
    val append: Boolean = false,
)

@Serializable
data class PartySelect(
    val entryId: Long = 0,
    val seekSeconds: Double = 0.0,
)

/** Start playing after [inNanos] (0 is now), seeking first when [seekSeconds] is set. */
@Serializable
data class PartyPlay(
    val inNanos: Long = 0,
    val seekSeconds: Double? = null,
)

@Serializable
data class PartyPause(
    val inNanos: Long = 0,
    val seekSeconds: Double? = null,
)

/** What the player should do to stay on the schedule; the core's `jam.PartyDirective`. */
@Serializable
data class PartyDirective(
    val mode: String = "off",
    val load: PartyLoad? = null,
    val select: PartySelect? = null,
    val play: PartyPlay? = null,
    val pause: PartyPause? = null,
    val seekSeconds: Double? = null,
    /** The playback speed to set; 0 leaves it as it is. */
    val rate: Double = 0.0,
    val entryId: Long = 0,
    val playing: Boolean = false,
    val expectedSeconds: Double = 0.0,
    val errorMillis: Double = 0.0,
)
