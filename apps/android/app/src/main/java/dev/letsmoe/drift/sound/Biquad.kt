package dev.letsmoe.drift.sound

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin

/** Width of every band: about two octaves at half its gain, so neighbouring bands overlap smoothly. */
const val EQUALIZER_BAND_Q = 0.9

/**
 * One peaking filter (RBJ audio EQ cookbook), already divided by a0. A gain of 0 dB is the
 * identity.
 */
class BiquadCoefficients(
    val b0: Double,
    val b1: Double,
    val b2: Double,
    val a1: Double,
    val a2: Double,
) {
    /** Gain of the filter at [frequencyHz] in decibels. */
    fun magnitudeDecibels(frequencyHz: Double, sampleRate: Double): Double {
        val omega = 2.0 * PI * frequencyHz / sampleRate
        val cosOmega = cos(omega)
        val cosTwoOmega = cos(2.0 * omega)
        val numerator = b0 * b0 + b1 * b1 + b2 * b2 +
            2.0 * (b0 * b1 + b1 * b2) * cosOmega + 2.0 * b0 * b2 * cosTwoOmega
        val denominator = 1.0 + a1 * a1 + a2 * a2 +
            2.0 * (a1 + a1 * a2) * cosOmega + 2.0 * a2 * cosTwoOmega
        return 10.0 * log10(numerator / denominator)
    }

    companion object {
        fun peaking(sampleRate: Double, centerHz: Double, gainDecibels: Double, q: Double = EQUALIZER_BAND_Q): BiquadCoefficients {
            val amplitude = 10.0.pow(gainDecibels / 40.0)
            val omega = 2.0 * PI * centerHz / sampleRate
            val alpha = sin(omega) / (2.0 * q)
            val cosOmega = cos(omega)
            val a0 = 1.0 + alpha / amplitude
            return BiquadCoefficients(
                b0 = (1.0 + alpha * amplitude) / a0,
                b1 = -2.0 * cosOmega / a0,
                b2 = (1.0 - alpha * amplitude) / a0,
                a1 = -2.0 * cosOmega / a0,
                a2 = (1.0 - alpha / amplitude) / a0,
            )
        }
    }
}

/** The memory of one filter on one channel (direct form II transposed). */
class BiquadState {
    private var delayOne = 0.0
    private var delayTwo = 0.0

    fun process(input: Double, coefficients: BiquadCoefficients): Double {
        val output = coefficients.b0 * input + delayOne
        delayOne = coefficients.b1 * input - coefficients.a1 * output + delayTwo
        delayTwo = coefficients.b2 * input - coefficients.a2 * output
        return output
    }

    fun clear() {
        delayOne = 0.0
        delayTwo = 0.0
    }
}

/**
 * The gain in decibels of all five bands together at each of [frequenciesHz], for drawing the
 * equaliser's curve and for checking it.
 */
fun equalizerResponseDecibels(gains: List<Float>, frequenciesHz: List<Double>, sampleRate: Double = 48_000.0): List<Double> {
    val filters = equalizerFilters(gains, sampleRate)
    return frequenciesHz.map { frequency ->
        var total = 0.0
        for (filter in filters) {
            if (filter != null) {
                total += filter.magnitudeDecibels(frequency, sampleRate)
            }
        }
        total
    }
}

/**
 * The filter of each band for [sampleRate]; a band that is flat, or lies too close to half the
 * sample rate for the filter to behave, has none.
 */
fun equalizerFilters(gains: List<Float>, sampleRate: Double): List<BiquadCoefficients?> {
    return EQUALIZER_BAND_FREQUENCIES_HZ.mapIndexed { bandIndex, centerHz ->
        bandFilter(sampleRate, centerHz, gains.getOrElse(bandIndex) { 0f })
    }
}

private fun bandFilter(sampleRate: Double, centerHz: Float, gain: Float): BiquadCoefficients? {
    if (gain == 0f || centerHz > sampleRate * HIGHEST_BAND_SHARE_OF_SAMPLE_RATE) {
        return null
    }
    return BiquadCoefficients.peaking(sampleRate, centerHz.toDouble(), gain.toDouble())
}

private const val HIGHEST_BAND_SHARE_OF_SAMPLE_RATE = 0.45

/**
 * How much the whole curve is turned down so boosted bands do not clip: half the largest boost.
 * The rest is left to the limiter, so a preset keeps most of its added loudness.
 */
fun equalizerPreampDecibels(gains: List<Float>): Float {
    val largestBoost = gains.maxOrNull() ?: 0f
    if (largestBoost <= 0f) {
        return 0f
    }
    return -largestBoost * PREAMP_SHARE_OF_BOOST
}

private const val PREAMP_SHARE_OF_BOOST = 0.5f
