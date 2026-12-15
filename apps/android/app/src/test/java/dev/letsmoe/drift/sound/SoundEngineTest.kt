package dev.letsmoe.drift.sound

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SAMPLE_RATE = 48_000

class SoundEngineTest {
    private fun engineWith(gains: List<Float>): SoundEngine {
        val equalizer = SharedEqualizer()
        equalizer.update(gains)
        val engine = SoundEngine(equalizer)
        engine.configure(SAMPLE_RATE, 1)
        return engine
    }

    // A mono sine at [frequencyHz], [amplitude] at its peak.
    private fun sine(frequencyHz: Double, amplitude: Double, seconds: Double = 0.5): FloatArray {
        val count = (SAMPLE_RATE * seconds).toInt()
        return FloatArray(count) { index -> (amplitude * sin(2.0 * PI * frequencyHz * index / SAMPLE_RATE)).toFloat() }
    }

    private fun peakOfSecondHalf(samples: FloatArray): Double {
        var peak = 0.0
        for (index in samples.size / 2 until samples.size) {
            peak = maxOf(peak, abs(samples[index].toDouble()))
        }
        return peak
    }

    @Test
    fun aFlatEqualiserAndNoGainLeaveTheAudioAlone() {
        val engine = engineWith(EqualizerPreset.Flat.gains)
        val samples = sine(440.0, 0.5)
        val original = samples.copyOf()

        engine.process(samples, samples.size)

        assertTrue(samples.contentEquals(original))
    }

    @Test
    fun theGainScalesTheAudioByThatManyDecibels() {
        val engine = engineWith(EqualizerPreset.Flat.gains)
        engine.targetGainDecibels = -6.0
        engine.clear()
        val samples = sine(440.0, 0.5)

        engine.process(samples, samples.size)

        assertEquals(0.5 * decibelsToFactor(-6.0), peakOfSecondHalf(samples), 1e-3)
    }

    @Test
    fun aBoostIsLimitedBelowFullScale() {
        val engine = engineWith(EqualizerPreset.Flat.gains)
        engine.targetGainDecibels = 6.0
        engine.clear()
        val samples = sine(440.0, 0.95)

        engine.process(samples, samples.size)

        assertTrue(peakOfSecondHalf(samples) < 1.0)
        assertTrue(peakOfSecondHalf(samples) > 0.95)
    }

    @Test
    fun theGainFollowsItsTargetSmoothlyInsteadOfJumping() {
        val engine = engineWith(EqualizerPreset.Flat.gains)
        val samples = FloatArray(SAMPLE_RATE / 2) { 0.5f }
        engine.process(samples.copyOf(), samples.size)
        engine.targetGainDecibels = -12.0

        engine.process(samples, samples.size)

        val firstStep = abs(samples[1] - samples[0])
        assertTrue("first step $firstStep", firstStep < 0.01f)
        assertEquals(0.5 * decibelsToFactor(-12.0), samples.last().toDouble(), 1e-3)
    }

    @Test
    fun bassBoostLiftsALowToneAndLeavesAHighOneAlone() {
        val engine = engineWith(EqualizerPreset.BassBoost.gains)
        val low = sine(60.0, 0.1, 1.0)
        val high = sine(14_000.0, 0.1, 1.0)

        engine.process(low, low.size)
        engine.configure(SAMPLE_RATE, 1)
        engine.process(high, high.size)

        val preamp = decibelsToFactor(equalizerPreampDecibels(EqualizerPreset.BassBoost.gains).toDouble())
        // 6 dB of boost at 60 Hz, less the preamp that keeps the curve from clipping.
        assertEquals(0.1 * decibelsToFactor(6.0) * preamp, peakOfSecondHalf(low), 0.01)
        assertEquals(0.1 * preamp, peakOfSecondHalf(high), 0.01)
    }

    @Test
    fun theFilterResponseMatchesTheBandGainAtItsCentre() {
        val response = equalizerResponseDecibels(listOf(0f, 0f, 6f, 0f, 0f), listOf(910.0, 60.0, 14_000.0))
        assertEquals(6.0, response[0], 0.01)
        assertEquals(0.0, response[1], 0.5)
        assertEquals(0.0, response[2], 0.5)
    }

    @Test
    fun aCutBandLowersItsFrequencies() {
        val response = equalizerResponseDecibels(listOf(0f, -8f, 0f, 0f, 0f), listOf(230.0))
        assertEquals(-8.0, response[0], 0.01)
    }

    @Test
    fun aBoostLowersTheWholeCurveByHalfTheBoost() {
        assertEquals(-3f, equalizerPreampDecibels(listOf(6f, 2f, 0f, -4f, 0f)), 1e-6f)
        assertEquals(0f, equalizerPreampDecibels(listOf(-3f, 0f, 0f, 0f, 0f)), 0f)
    }

    @Test
    fun theLimiterLeavesQuietAudioAloneAndKeepsLoudAudioBelowOne() {
        assertEquals(0.5, softLimit(0.5), 0.0)
        assertEquals(-0.5, softLimit(-0.5), 0.0)
        assertTrue(softLimit(3.0) < 1.0)
        assertTrue(softLimit(-3.0) > -1.0)
        assertTrue(softLimit(1.2) > softLimit(0.9))
    }
}
