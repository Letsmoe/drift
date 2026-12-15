package dev.letsmoe.drift.sound

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BandGainTest {
    @Test
    fun theSliderEndsAreTheGainLimits() {
        assertEquals(-EQUALIZER_GAIN_LIMIT_DECIBELS, bandGainForFraction(0f), 0f)
        assertEquals(EQUALIZER_GAIN_LIMIT_DECIBELS, bandGainForFraction(1f), 0f)
        assertEquals(EQUALIZER_GAIN_LIMIT_DECIBELS, bandGainForFraction(3f), 0f)
    }

    @Test
    fun theMiddleSnapsToFlat() {
        assertEquals(0f, bandGainForFraction(0.5f), 0f)
        assertEquals(0f, bandGainForFraction(0.51f), 0f)
    }

    @Test
    fun gainsComeInHalfDecibelSteps() {
        val gain = bandGainForFraction(0.7f)
        assertEquals(0f, gain % BAND_GAIN_STEP_DECIBELS, 1e-6f)
    }

    @Test
    fun aGainMapsBackToItsFraction() {
        for (gain in listOf(-12f, -6f, 0f, 3.5f, 12f)) {
            assertEquals(gain, bandGainForFraction(fractionForBandGain(gain)), 0f)
        }
    }

    @Test
    fun gainsAndFrequenciesAreLabelled() {
        assertEquals("+3.5 dB", formatBandGain(3.5f))
        assertEquals("-2 dB", formatBandGain(-2f))
        assertEquals("0 dB", formatBandGain(0f))
        assertEquals("60 Hz", formatBandFrequency(60f))
        assertEquals("3.6 kHz", formatBandFrequency(3_600f))
        assertEquals("14 kHz", formatBandFrequency(14_000f))
    }

    @Test
    fun theCurveFrequenciesRunFromTwentyHertzToTwentyKilohertz() {
        val frequencies = curveFrequencies(64)
        assertEquals(64, frequencies.size)
        assertEquals(20.0, frequencies.first(), 1e-9)
        assertEquals(20_000.0, frequencies.last(), 1e-6)
        assertTrue(frequencies.zipWithNext().all { (low, high) -> high > low })
    }
}
