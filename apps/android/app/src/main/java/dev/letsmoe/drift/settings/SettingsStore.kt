package dev.letsmoe.drift.settings

import dev.letsmoe.drift.sound.EqualizerSettings
import kotlinx.coroutines.flow.StateFlow

/** Allowed crossfade lengths; the same limits and default as the desktop app. */
object CrossfadeSeconds {
    const val MIN = 1
    const val MAX = 12
    const val DEFAULT = 6
}

/**
 * User preferences, kept on the device. Each setting is a [StateFlow] holding its current value
 * plus a setter that updates the flow and persists the value. Features add their own settings here.
 */
interface SettingsStore {
    val crossfadeEnabled: StateFlow<Boolean>
    val crossfadeSeconds: StateFlow<Int>
    val downloadOnlyOnWifi: StateFlow<Boolean>

    /** Whether lyrics may be looked up on lrclib.net, which sends the track's metadata to a third party. Off by default. */
    val allowLrclibLyrics: StateFlow<Boolean>

    /** Whether a notification announces new releases from followed artists. Off by default. */
    val newReleaseNotifications: StateFlow<Boolean>

    /**
     * How much earlier (positive) or later (negative) this phone plays in a jam's party speaker, in
     * milliseconds, to line it up with the other phones by ear. Kept per device.
     */
    val partyOffsetMillis: StateFlow<Int>

    /** Whether quiet and loud songs are brought to about the same level. On by default. */
    val normalizeVolume: StateFlow<Boolean>

    /** The equaliser: off and flat by default. */
    val equalizer: StateFlow<EqualizerSettings>

    /**
     * Data saver, switched by hand for mobile data: lower audio quality, no look-ups ahead of time
     * (next song's lyrics, a loaded-ahead or crossfaded next song, Discover's heat maps) and less
     * buffering. Downloads and the party speaker keep the best quality. Off by default.
     */
    val dataSaver: StateFlow<Boolean>

    /** The IDs of the one-time hints (coach marks) the user has been shown; each is shown once ever. */
    val seenCoachMarks: StateFlow<Set<String>>

    fun markCoachMarkSeen(id: String)

    fun setNormalizeVolume(enabled: Boolean)

    fun setDataSaver(enabled: Boolean)

    fun setEqualizer(settings: EqualizerSettings)

    fun setCrossfadeEnabled(enabled: Boolean)

    /** Values outside [CrossfadeSeconds.MIN]..[CrossfadeSeconds.MAX] are clamped. */
    fun setCrossfadeSeconds(seconds: Int)

    fun setDownloadOnlyOnWifi(enabled: Boolean)

    fun setAllowLrclibLyrics(allowed: Boolean)

    fun setNewReleaseNotifications(enabled: Boolean)

    fun setPartyOffsetMillis(millis: Int)
}
