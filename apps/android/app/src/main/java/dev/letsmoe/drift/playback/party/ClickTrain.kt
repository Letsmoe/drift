package dev.letsmoe.drift.playback.party

import kotlin.math.PI
import kotlin.math.roundToLong
import kotlin.math.sin

private const val CLICK_MILLIS = 6
private const val CLICK_HERTZ = 2_000.0
private const val CLICK_PEAK = 0.8
private const val NANOS_PER_SECOND = 1_000_000_000.0
private const val MILLIS_PER_SECOND = 1000

/** The samples of one click: a few milliseconds of a 2 kHz tone with a fast fade, loud enough to hear over music. */
fun renderClick(sampleRate: Int): ShortArray {
    val length = sampleRate * CLICK_MILLIS / MILLIS_PER_SECOND
    val samples = ShortArray(length)
    for (index in 0 until length) {
        val fade = 1.0 - index.toDouble() / length
        val wave = sin(2 * PI * CLICK_HERTZ * index / sampleRate)
        samples[index] = (wave * fade * fade * CLICK_PEAK * Short.MAX_VALUE).toInt().toShort()
    }
    return samples
}

/**
 * The frame to write a click at so it is heard at [targetNanos] (a System.nanoTime reading), from an
 * AudioTrack timestamp that says frame [timestampFrame] reached the output at [timestampNanos]. The
 * timestamp is taken at the hardware, so the output delay is already inside it.
 */
fun clickFrameFor(targetNanos: Long, timestampFrame: Long, timestampNanos: Long, sampleRate: Int): Long {
    val framesAhead = (targetNanos - timestampNanos) / NANOS_PER_SECOND * sampleRate
    return timestampFrame + framesAhead.roundToLong()
}

/** The nanoTime readings a tick test clicks at, [intervalMillis] apart from [startNanos]. */
fun clickTimes(startNanos: Long, count: Int, intervalMillis: Int): List<Long> =
    List(count) { position -> startNanos + position * intervalMillis * NANOS_PER_MILLI }

private const val NANOS_PER_MILLI = 1_000_000L
