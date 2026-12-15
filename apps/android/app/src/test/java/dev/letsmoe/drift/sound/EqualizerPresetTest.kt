package dev.letsmoe.drift.sound

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualizerPresetTest {
    @Test
    fun everyPresetHasOneGainPerBand() {
        for (preset in EqualizerPreset.entries) {
            assertEquals(preset.label, EQUALIZER_BAND_COUNT, preset.gains.size)
        }
    }

    @Test
    fun presetGainsStayWithinTheLimit() {
        for (preset in EqualizerPreset.entries) {
            for (gain in preset.gains) {
                assertTrue("${preset.label}: $gain", gain in -EQUALIZER_GAIN_LIMIT_DECIBELS..EQUALIZER_GAIN_LIMIT_DECIBELS)
            }
        }
    }

    @Test
    fun flatChangesNothing() {
        assertEquals(listOf(0f, 0f, 0f, 0f, 0f), EqualizerPreset.Flat.gains)
    }

    @Test
    fun theNamedPresetsShapeTheBandsTheyAreNamedFor() {
        val gains = { preset: EqualizerPreset -> preset.gains }
        assertTrue(gains(EqualizerPreset.BassBoost).first() > gains(EqualizerPreset.BassBoost).last())
        assertTrue(gains(EqualizerPreset.Treble).last() > gains(EqualizerPreset.Treble).first())
        val vocal = gains(EqualizerPreset.Vocal)
        assertTrue(vocal[2] > vocal[0] && vocal[3] > vocal[4])
        val loudness = gains(EqualizerPreset.Loudness)
        assertTrue(loudness[0] > loudness[2] && loudness[4] > loudness[2])
    }

    @Test
    fun presetsAreFoundByTheirStoredId() {
        for (preset in EqualizerPreset.entries) {
            assertEquals(preset, EqualizerPreset.fromId(preset.id))
        }
        assertEquals(EqualizerPreset.Flat, EqualizerPreset.fromId("something removed"))
        assertEquals(EqualizerPreset.Flat, EqualizerPreset.fromId(null))
    }

    @Test
    fun theSettingsHearTheirPresetOnlyWhileOn() {
        val settings = EqualizerSettings(isEnabled = false, preset = EqualizerPreset.BassBoost)
        assertEquals(EqualizerPreset.Flat.gains, settings.effectiveGains)
        assertEquals(EqualizerPreset.BassBoost.gains, settings.withEnabled(true).effectiveGains)
        assertEquals(EqualizerPreset.BassBoost.gains, settings.shownGains)
    }

    @Test
    fun movingABandStartsFromWhatTheSlidersShowedAndBecomesCustom() {
        val settings = EqualizerSettings(isEnabled = true, preset = EqualizerPreset.Vocal)

        val moved = settings.withBandGain(0, 3f)

        assertEquals(EqualizerPreset.Custom, moved.preset)
        assertEquals(listOf(3f, -1f, 2.5f, 3.5f, 0.5f), moved.effectiveGains)
    }

    @Test
    fun aBandGainIsLimited() {
        val moved = EqualizerSettings(isEnabled = true).withBandGain(2, 40f)
        assertEquals(EQUALIZER_GAIN_LIMIT_DECIBELS, moved.effectiveGains[2], 0f)
    }

    @Test
    fun choosingCustomKeepsTheCurrentCurve() {
        val settings = EqualizerSettings(isEnabled = true, preset = EqualizerPreset.Treble)
        val custom = settings.withPreset(EqualizerPreset.Custom)
        assertEquals(EqualizerPreset.Treble.gains, custom.effectiveGains)
    }

    @Test
    fun customGainsSurviveStoring() {
        val gains = listOf(1.5f, -2f, 0f, 4f, -0.5f)
        assertEquals(gains, EqualizerSettings.decodeGains(EqualizerSettings.encodeGains(gains)))
    }

    @Test
    fun brokenStoredGainsGiveFlat() {
        assertEquals(EqualizerPreset.Flat.gains, EqualizerSettings.decodeGains(null))
        assertEquals(EqualizerPreset.Flat.gains, EqualizerSettings.decodeGains("1,2,3"))
        assertEquals(EqualizerPreset.Flat.gains, EqualizerSettings.decodeGains("1,2,x,4,5"))
    }
}
