package dev.letsmoe.drift.jam

import dev.letsmoe.drift.core.model.JamMemberSync
import dev.letsmoe.drift.core.model.JamRole
import dev.letsmoe.drift.core.model.JamState
import dev.letsmoe.drift.core.model.JamStatus
import kotlin.math.abs
import kotlin.math.roundToInt

/** The pure part of the party speaker's screens: what to show for its state. */

private const val GOOD_QUALITY = 0.7
private const val FAIR_QUALITY = 0.35
private const val SUB_MILLISECOND = 1.0
private const val ROUND_UP_MILLIS = 10.0

val JamState.isPartyOn: Boolean
    get() = party.enabled

/** A phone that plays the party speaker's schedule: the host's own, or a guest that is connected to the host. */
val JamState.isPlayingParty: Boolean
    get() = party.enabled && (role == JamRole.Host || (role == JamRole.Guest && status in setOf(JamStatus.Connected, JamStatus.Reconnecting)))

/** How far along a phone is, for the colour of its dot. */
enum class SyncTone {
    /** Playing in step with the host. */
    Good,

    /** A little off, and being corrected. */
    Fair,

    /** Far off, or not playing yet. */
    Poor,

    /** No figures yet. */
    Unknown,
}

fun syncToneOf(sync: JamMemberSync?): SyncTone {
    if (sync == null || !sync.synced) {
        return SyncTone.Unknown
    }
    if (sync.quality >= GOOD_QUALITY) {
        return SyncTone.Good
    }
    if (sync.quality >= FAIR_QUALITY) {
        return SyncTone.Fair
    }
    return SyncTone.Poor
}

/** One line about a phone: how well it is in step, and by how many milliseconds it is off. */
fun syncSummary(sync: JamMemberSync?): String {
    if (sync == null || !sync.synced) {
        return "Syncing the clock"
    }
    val label = when (syncToneOf(sync)) {
        SyncTone.Good -> "In sync"
        SyncTone.Fair -> "Catching up"
        SyncTone.Poor -> "Out of sync"
        SyncTone.Unknown -> "Syncing the clock"
    }
    return "$label, ${formatMillis(sync.errorMillis)} off"
}

/** Milliseconds for people: "under 1 ms", "7 ms", "120 ms". */
fun formatMillis(millis: Double): String {
    val size = abs(millis)
    if (size < SUB_MILLISECOND) {
        return "under 1 ms"
    }
    if (size < ROUND_UP_MILLIS) {
        return "${tenths(size)} ms"
    }
    return "${size.roundToInt()} ms"
}

// 3.0 reads "3" and 2.54 reads "2.5".
private fun tenths(size: Double): String {
    val rounded = (size * 10).roundToInt() / 10.0
    if (rounded == rounded.toInt().toDouble()) {
        return rounded.toInt().toString()
    }
    return rounded.toString()
}

/** What the slider's offset does: a positive one makes this phone play earlier, a negative one later. */
fun offsetLabel(offsetMillis: Int): String {
    if (offsetMillis == 0) {
        return "No offset"
    }
    if (offsetMillis > 0) {
        return "+$offsetMillis ms, this phone plays earlier"
    }
    return "$offsetMillis ms, this phone plays later"
}
