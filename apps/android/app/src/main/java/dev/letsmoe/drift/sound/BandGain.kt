package dev.letsmoe.drift.sound

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.round

/** A band moves in steps of this many decibels. */
const val BAND_GAIN_STEP_DECIBELS = 0.5f

/** Within this distance of the middle a band snaps to 0 dB, so flat is easy to hit. */
private const val SNAP_TO_FLAT_DECIBELS = 0.4f

private const val LOWEST_CURVE_FREQUENCY_HZ = 20.0
private const val HIGHEST_CURVE_FREQUENCY_HZ = 20_000.0

/**
 * The gain a slider position stands for: [fraction] is 0 at the bottom (full cut) and 1 at the
 * top (full boost). The result is rounded to [BAND_GAIN_STEP_DECIBELS] and snaps to 0 near the middle.
 */
fun bandGainForFraction(fraction: Float): Float {
    val clamped = fraction.coerceIn(0f, 1f)
    val raw = (clamped * 2f - 1f) * EQUALIZER_GAIN_LIMIT_DECIBELS
    val stepped = round(raw / BAND_GAIN_STEP_DECIBELS) * BAND_GAIN_STEP_DECIBELS
    if (abs(stepped) <= SNAP_TO_FLAT_DECIBELS) {
        return 0f
    }
    return stepped
}

/** Where on a slider (0 at the bottom, 1 at the top) a gain sits. */
fun fractionForBandGain(gainDecibels: Float): Float {
    val clamped = gainDecibels.coerceIn(-EQUALIZER_GAIN_LIMIT_DECIBELS, EQUALIZER_GAIN_LIMIT_DECIBELS)
    return (clamped / EQUALIZER_GAIN_LIMIT_DECIBELS + 1f) / 2f
}

/** "+3.5 dB", "-2 dB" and "0 dB". */
fun formatBandGain(gainDecibels: Float): String {
    if (gainDecibels == 0f) {
        return "0 dB"
    }
    var sign = "+"
    if (gainDecibels < 0f) {
        sign = "-"
    }
    val magnitude = abs(gainDecibels)
    if (magnitude == round(magnitude)) {
        return "$sign${magnitude.toInt()} dB"
    }
    return "$sign$magnitude dB"
}

/** "60 Hz" and "3.6 kHz". */
fun formatBandFrequency(frequencyHz: Float): String {
    if (frequencyHz < 1_000f) {
        return "${frequencyHz.toInt()} Hz"
    }
    val kilohertz = frequencyHz / 1_000f
    if (kilohertz == round(kilohertz)) {
        return "${kilohertz.toInt()} kHz"
    }
    return "$kilohertz kHz"
}

/** [count] frequencies spaced evenly on a log scale from 20 Hz to 20 kHz, for drawing the curve. */
fun curveFrequencies(count: Int): List<Double> {
    val octaves = HIGHEST_CURVE_FREQUENCY_HZ / LOWEST_CURVE_FREQUENCY_HZ
    return List(count) { index ->
        LOWEST_CURVE_FREQUENCY_HZ * octaves.pow(index.toDouble() / (count - 1))
    }
}
