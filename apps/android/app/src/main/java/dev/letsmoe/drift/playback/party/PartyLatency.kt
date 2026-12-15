package dev.letsmoe.drift.playback.party

import kotlin.math.roundToInt

/** Where the sound leaves the phone, which decides how much delay the platform does not report. */
enum class OutputRoute {
    Speaker,
    Wired,
    Usb,
    BluetoothA2dp,
    BluetoothLe,
    Other,
}

private const val MILLIS_PER_SECOND = 1000.0
private const val MIN_HARDWARE_MILLIS = 5.0
private const val MAX_HARDWARE_MILLIS = 400.0

// The audio server mixes in buffers of this many periods before the sound reaches the hardware.
private const val BUFFER_PERIODS = 2.5
private const val FALLBACK_HARDWARE_MILLIS = 40.0

// What the platform does not report: a Bluetooth link adds its encoder and radio delay, typically
// 150 to 250 ms for A2DP and around 80 ms for LE Audio. The user's own offset corrects the rest.
private const val A2DP_EXTRA_MILLIS = 170.0
private const val LE_AUDIO_EXTRA_MILLIS = 80.0

/** The delay the user's slider may add or take away, in milliseconds. */
const val MAX_MANUAL_OFFSET_MILLIS = 500
const val MANUAL_OFFSET_STEP_MILLIS = 5

/**
 * The delay between starting the player and sound at the phone's own output, in milliseconds. The
 * latency AudioTrack reports includes its own buffer, which a started player has already filled, so
 * the buffer is taken off; without a report the audio server's period size gives an estimate.
 */
fun estimateHardwareLatencyMillis(
    reportedLatencyMillis: Double?,
    trackBufferMillis: Double,
    framesPerBuffer: Int,
    sampleRate: Int,
): Double {
    if (reportedLatencyMillis != null && reportedLatencyMillis > 0.0) {
        val withoutBuffer = reportedLatencyMillis - trackBufferMillis
        return withoutBuffer.coerceIn(MIN_HARDWARE_MILLIS, MAX_HARDWARE_MILLIS)
    }
    if (framesPerBuffer <= 0 || sampleRate <= 0) {
        return FALLBACK_HARDWARE_MILLIS
    }
    val periodMillis = framesPerBuffer * MILLIS_PER_SECOND / sampleRate
    return (periodMillis * BUFFER_PERIODS).coerceIn(MIN_HARDWARE_MILLIS, MAX_HARDWARE_MILLIS)
}

/** The delay a route adds that the platform does not report. */
fun routeExtraMillis(route: OutputRoute): Double =
    when (route) {
        OutputRoute.BluetoothA2dp -> A2DP_EXTRA_MILLIS
        OutputRoute.BluetoothLe -> LE_AUDIO_EXTRA_MILLIS
        OutputRoute.Speaker, OutputRoute.Wired, OutputRoute.Usb, OutputRoute.Other -> 0.0
    }

/** The delay the core is told about besides the hardware's: the route's, and the user's own offset. */
fun extraDelayMillis(route: OutputRoute, manualOffsetMillis: Int): Double =
    routeExtraMillis(route) + manualOffsetMillis.coerceIn(-MAX_MANUAL_OFFSET_MILLIS, MAX_MANUAL_OFFSET_MILLIS)

/** Rounds a slider value to the offset step, so the stored value is one the slider can show. */
fun snapOffset(millis: Float): Int {
    val steps = (millis / MANUAL_OFFSET_STEP_MILLIS).roundToInt()
    return (steps * MANUAL_OFFSET_STEP_MILLIS).coerceIn(-MAX_MANUAL_OFFSET_MILLIS, MAX_MANUAL_OFFSET_MILLIS)
}
