package dev.letsmoe.drift.settings

import dev.letsmoe.drift.home.decodeSeenCoachMarks
import dev.letsmoe.drift.home.encodeSeenCoachMarks
import dev.letsmoe.drift.playback.party.MAX_MANUAL_OFFSET_MILLIS
import dev.letsmoe.drift.sound.EqualizerPreset
import dev.letsmoe.drift.sound.EqualizerSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Platform key-value persistence behind [StoredSettings]; a missing key reads as null. */
interface SettingsStorage {
    fun readBoolean(key: String): Boolean?
    fun readInt(key: String): Int?
    fun writeBoolean(key: String, value: Boolean)
    fun writeInt(key: String, value: Int)
    fun readString(key: String): String?
    fun writeString(key: String, value: String)
}

private const val CROSSFADE_ENABLED_KEY = "crossfade_enabled"
private const val CROSSFADE_SECONDS_KEY = "crossfade_seconds"
private const val DOWNLOAD_ONLY_ON_WIFI_KEY = "download_only_on_wifi"
private const val ALLOW_LRCLIB_LYRICS_KEY = "allow_lrclib_lyrics"
private const val NEW_RELEASE_NOTIFICATIONS_KEY = "new_release_notifications"
private const val PARTY_OFFSET_KEY = "party_offset_millis"
private const val NORMALIZE_VOLUME_KEY = "normalize_volume"
private const val EQUALIZER_ENABLED_KEY = "equalizer_enabled"
private const val EQUALIZER_PRESET_KEY = "equalizer_preset"
private const val EQUALIZER_CUSTOM_GAINS_KEY = "equalizer_custom_gains"
private const val DATA_SAVER_KEY = "data_saver"
private const val SEEN_COACH_MARKS_KEY = "seen_coach_marks"

/** [SettingsStore] that loads its values once from a [SettingsStorage] and writes every change back. */
class StoredSettings(private val storage: SettingsStorage) : SettingsStore {
    private val crossfadeEnabledState = MutableStateFlow(storage.readBoolean(CROSSFADE_ENABLED_KEY) == true)
    private val crossfadeSecondsState = MutableStateFlow(loadCrossfadeSeconds())
    private val downloadOnlyOnWifiState = MutableStateFlow(storage.readBoolean(DOWNLOAD_ONLY_ON_WIFI_KEY) != false)
    private val allowLrclibLyricsState = MutableStateFlow(storage.readBoolean(ALLOW_LRCLIB_LYRICS_KEY) == true)

    private val newReleaseNotificationsState =
        MutableStateFlow(storage.readBoolean(NEW_RELEASE_NOTIFICATIONS_KEY) == true)

    override val newReleaseNotifications: StateFlow<Boolean> = newReleaseNotificationsState

    private val partyOffsetState = MutableStateFlow(loadPartyOffset())

    override val partyOffsetMillis: StateFlow<Int> = partyOffsetState

    private val normalizeVolumeState = MutableStateFlow(storage.readBoolean(NORMALIZE_VOLUME_KEY) != false)
    private val equalizerState = MutableStateFlow(loadEqualizer())
    private val dataSaverState = MutableStateFlow(storage.readBoolean(DATA_SAVER_KEY) == true)

    override val dataSaver: StateFlow<Boolean> = dataSaverState

    private val seenCoachMarksState = MutableStateFlow(decodeSeenCoachMarks(storage.readString(SEEN_COACH_MARKS_KEY)))

    override val seenCoachMarks: StateFlow<Set<String>> = seenCoachMarksState
    override val normalizeVolume: StateFlow<Boolean> = normalizeVolumeState
    override val equalizer: StateFlow<EqualizerSettings> = equalizerState
    override val crossfadeEnabled: StateFlow<Boolean> = crossfadeEnabledState
    override val crossfadeSeconds: StateFlow<Int> = crossfadeSecondsState
    override val downloadOnlyOnWifi: StateFlow<Boolean> = downloadOnlyOnWifiState
    override val allowLrclibLyrics: StateFlow<Boolean> = allowLrclibLyricsState

    override fun setCrossfadeEnabled(enabled: Boolean) {
        crossfadeEnabledState.value = enabled
        storage.writeBoolean(CROSSFADE_ENABLED_KEY, enabled)
    }

    override fun setCrossfadeSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(CrossfadeSeconds.MIN, CrossfadeSeconds.MAX)
        crossfadeSecondsState.value = clamped
        storage.writeInt(CROSSFADE_SECONDS_KEY, clamped)
    }

    override fun setDownloadOnlyOnWifi(enabled: Boolean) {
        downloadOnlyOnWifiState.value = enabled
        storage.writeBoolean(DOWNLOAD_ONLY_ON_WIFI_KEY, enabled)
    }

    override fun setAllowLrclibLyrics(allowed: Boolean) {
        allowLrclibLyricsState.value = allowed
        storage.writeBoolean(ALLOW_LRCLIB_LYRICS_KEY, allowed)
    }

    override fun setNewReleaseNotifications(enabled: Boolean) {
        newReleaseNotificationsState.value = enabled
        storage.writeBoolean(NEW_RELEASE_NOTIFICATIONS_KEY, enabled)
    }

    override fun setPartyOffsetMillis(millis: Int) {
        val clamped = millis.coerceIn(-MAX_MANUAL_OFFSET_MILLIS, MAX_MANUAL_OFFSET_MILLIS)
        partyOffsetState.value = clamped
        storage.writeInt(PARTY_OFFSET_KEY, clamped)
    }

    override fun markCoachMarkSeen(id: String) {
        val seen = seenCoachMarksState.value + id
        seenCoachMarksState.value = seen
        storage.writeString(SEEN_COACH_MARKS_KEY, encodeSeenCoachMarks(seen))
    }

    override fun setNormalizeVolume(enabled: Boolean) {
        normalizeVolumeState.value = enabled
        storage.writeBoolean(NORMALIZE_VOLUME_KEY, enabled)
    }

    override fun setDataSaver(enabled: Boolean) {
        dataSaverState.value = enabled
        storage.writeBoolean(DATA_SAVER_KEY, enabled)
    }

    override fun setEqualizer(settings: EqualizerSettings) {
        equalizerState.value = settings
        storage.writeBoolean(EQUALIZER_ENABLED_KEY, settings.isEnabled)
        storage.writeString(EQUALIZER_PRESET_KEY, settings.preset.id)
        storage.writeString(EQUALIZER_CUSTOM_GAINS_KEY, EqualizerSettings.encodeGains(settings.customGains))
    }

    private fun loadEqualizer(): EqualizerSettings {
        return EqualizerSettings(
            isEnabled = storage.readBoolean(EQUALIZER_ENABLED_KEY) == true,
            preset = EqualizerPreset.fromId(storage.readString(EQUALIZER_PRESET_KEY)),
            customGains = EqualizerSettings.decodeGains(storage.readString(EQUALIZER_CUSTOM_GAINS_KEY)),
        )
    }

    private fun loadPartyOffset(): Int {
        val stored = storage.readInt(PARTY_OFFSET_KEY)
        if (stored == null) {
            return 0
        }
        return stored.coerceIn(-MAX_MANUAL_OFFSET_MILLIS, MAX_MANUAL_OFFSET_MILLIS)
    }

    private fun loadCrossfadeSeconds(): Int {
        val stored = storage.readInt(CROSSFADE_SECONDS_KEY)
        if (stored == null || stored < CrossfadeSeconds.MIN) {
            return CrossfadeSeconds.DEFAULT
        }
        return stored.coerceAtMost(CrossfadeSeconds.MAX)
    }
}
