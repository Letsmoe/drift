package dev.letsmoe.drift.settings

import dev.letsmoe.drift.sound.EqualizerPreset
import dev.letsmoe.drift.sound.EqualizerSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class MapStorage : SettingsStorage {
    val values = mutableMapOf<String, Any>()

    override fun readBoolean(key: String): Boolean? = values[key] as Boolean?
    override fun readInt(key: String): Int? = values[key] as Int?
    override fun writeBoolean(key: String, value: Boolean) {
        values[key] = value
    }

    override fun writeInt(key: String, value: Int) {
        values[key] = value
    }

    override fun readString(key: String): String? = values[key] as String?

    override fun writeString(key: String, value: String) {
        values[key] = value
    }
}

class StoredSettingsTest {
    @Test
    fun volumeIsEvenedOutUntilTheUserTurnsItOff() {
        val storage = MapStorage()
        val settings = StoredSettings(storage)
        assertTrue(settings.normalizeVolume.value)

        settings.setNormalizeVolume(false)

        assertFalse(StoredSettings(storage).normalizeVolume.value)
    }

    @Test
    fun theEqualiserStartsOffAndFlatAndSurvivesARestart() {
        val storage = MapStorage()
        val settings = StoredSettings(storage)
        assertFalse(settings.equalizer.value.isEnabled)
        assertEquals(EqualizerPreset.Flat, settings.equalizer.value.preset)

        val chosen = EqualizerSettings(isEnabled = true, preset = EqualizerPreset.Vocal)
            .withBandGain(1, 2.5f)
        settings.setEqualizer(chosen)

        assertEquals(chosen, StoredSettings(storage).equalizer.value)
    }

    @Test
    fun startsWithDefaults() {
        val settings = StoredSettings(MapStorage())
        assertFalse(settings.crossfadeEnabled.value)
        assertEquals(CrossfadeSeconds.DEFAULT, settings.crossfadeSeconds.value)
        assertTrue(settings.downloadOnlyOnWifi.value)
    }

    @Test
    fun changesSurviveARestart() {
        val storage = MapStorage()
        val settings = StoredSettings(storage)
        settings.setCrossfadeEnabled(true)
        settings.setCrossfadeSeconds(9)
        settings.setDownloadOnlyOnWifi(false)

        val reloaded = StoredSettings(storage)
        assertTrue(reloaded.crossfadeEnabled.value)
        assertEquals(9, reloaded.crossfadeSeconds.value)
        assertFalse(reloaded.downloadOnlyOnWifi.value)
    }

    @Test
    fun lrclibLyricsAreOffUntilTheUserAllowsThem() {
        val storage = MapStorage()
        val settings = StoredSettings(storage)
        assertFalse(settings.allowLrclibLyrics.value)

        settings.setAllowLrclibLyrics(true)
        assertTrue(StoredSettings(storage).allowLrclibLyrics.value)
    }

    @Test
    fun newReleaseNotificationsAreOffUntilTheUserTurnsThemOn() {
        val storage = MapStorage()
        val settings = StoredSettings(storage)
        assertFalse(settings.newReleaseNotifications.value)

        settings.setNewReleaseNotifications(true)
        assertTrue(StoredSettings(storage).newReleaseNotifications.value)
    }

    @Test
    fun clampsCrossfadeSeconds() {
        val settings = StoredSettings(MapStorage())
        settings.setCrossfadeSeconds(99)
        assertEquals(CrossfadeSeconds.MAX, settings.crossfadeSeconds.value)
        settings.setCrossfadeSeconds(0)
        assertEquals(CrossfadeSeconds.MIN, settings.crossfadeSeconds.value)
    }

    @Test
    fun repairsOutOfRangeStoredSeconds() {
        val storage = MapStorage()
        storage.writeInt("crossfade_seconds", 0)
        assertEquals(CrossfadeSeconds.DEFAULT, StoredSettings(storage).crossfadeSeconds.value)
        storage.writeInt("crossfade_seconds", 40)
        assertEquals(CrossfadeSeconds.MAX, StoredSettings(storage).crossfadeSeconds.value)
    }
}
