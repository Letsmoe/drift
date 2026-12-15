package dev.letsmoe.drift.sound

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.tanh

/** The gains of the equaliser's bands at one moment; [version] tells a player the curve changed. */
class EqualizerCurve(val version: Int, val gains: List<Float>)

/**
 * The equaliser every player of the app listens to, so the main player and the one that fades the
 * ending song out of a crossfade sound the same. Written from the main thread, read on the audio
 * threads.
 */
class SharedEqualizer {
    @Volatile
    var curve: EqualizerCurve = EqualizerCurve(0, EqualizerPreset.Flat.gains)
        private set

    fun update(gains: List<Float>) {
        curve = EqualizerCurve(curve.version + 1, gains)
    }
}

private const val LIMITER_KNEE = 0.8
private const val GAIN_SMOOTHING_SECONDS = 0.02
private const val GAIN_SNAP_DISTANCE = 1e-4

/** Soft limiter: untouched up to [LIMITER_KNEE], then bending towards 1 so a boost never clips hard. */
fun softLimit(sample: Double): Double {
    val magnitude = abs(sample)
    if (magnitude <= LIMITER_KNEE) {
        return sample
    }
    val headroom = 1.0 - LIMITER_KNEE
    return sign(sample) * (LIMITER_KNEE + headroom * tanh((magnitude - LIMITER_KNEE) / headroom))
}

fun decibelsToFactor(decibels: Double): Double = 10.0.pow(decibels / 20.0)

/**
 * Applies the equaliser and the loudness gain to interleaved float samples. It holds no Android
 * types, so it can be tested; [SoundProcessor] feeds it the player's audio.
 *
 * The gain follows [targetGainDecibels] smoothly, so switching normalisation on or off in the middle
 * of a song does not click. Everything is left alone while the equaliser is flat and the gain is 0 dB.
 */
class SoundEngine(private val equalizer: SharedEqualizer) {
    /** Loudness gain in decibels, written from any thread. */
    @Volatile
    var targetGainDecibels: Double = 0.0

    private var sampleRate = 48_000.0
    private var channelCount = 2
    private var channelStates = emptyArray<Array<BiquadState>>()
    private var filters: List<BiquadCoefficients?> = emptyList()
    private var appliedCurveVersion = -1
    private var preampDecibels = 0.0
    private var currentFactor = 1.0
    private var smoothingFactor = 0.0

    fun configure(newSampleRate: Int, newChannelCount: Int) {
        sampleRate = newSampleRate.toDouble()
        channelCount = newChannelCount
        smoothingFactor = 1.0 - exp(-1.0 / (GAIN_SMOOTHING_SECONDS * sampleRate))
        channelStates = Array(channelCount) { Array(EQUALIZER_BAND_COUNT) { BiquadState() } }
        appliedCurveVersion = -1
        clear()
    }

    /** A seek or a new song: the filters forget the audio before it and the gain jumps to its target. */
    fun clear() {
        for (states in channelStates) {
            for (state in states) {
                state.clear()
            }
        }
        currentFactor = targetFactor()
    }

    /** Processes [frameCount] frames in place. */
    fun process(samples: FloatArray, frameCount: Int) {
        followEqualizer()
        val targetFactor = targetFactor()
        if (!isActive(targetFactor)) {
            return
        }
        for (frame in 0 until frameCount) {
            currentFactor += (targetFactor - currentFactor) * smoothingFactor
            if (abs(targetFactor - currentFactor) < GAIN_SNAP_DISTANCE) {
                currentFactor = targetFactor
            }
            processFrame(samples, frame * channelCount)
        }
    }

    private fun processFrame(samples: FloatArray, firstIndex: Int) {
        for (channel in 0 until channelCount) {
            var value = samples[firstIndex + channel].toDouble()
            value = filterBands(channel, value)
            samples[firstIndex + channel] = softLimit(value * currentFactor).toFloat()
        }
    }

    private fun filterBands(channel: Int, input: Double): Double {
        var value = input
        val states = channelStates[channel]
        for (bandIndex in filters.indices) {
            val coefficients = filters[bandIndex]
            if (coefficients != null) {
                value = states[bandIndex].process(value, coefficients)
            }
        }
        return value
    }

    private fun isActive(targetFactor: Double): Boolean {
        val hasFilter = filters.any { coefficients -> coefficients != null }
        return hasFilter || targetFactor != 1.0 || currentFactor != 1.0
    }

    private fun targetFactor(): Double = decibelsToFactor(targetGainDecibels + preampDecibels)

    // Coefficients change in place; the filter memory stays, which is smooth enough for a slider.
    private fun followEqualizer() {
        val curve = equalizer.curve
        if (curve.version == appliedCurveVersion) {
            return
        }
        appliedCurveVersion = curve.version
        filters = equalizerFilters(curve.gains, sampleRate)
        preampDecibels = equalizerPreampDecibels(curve.gains).toDouble()
    }
}
