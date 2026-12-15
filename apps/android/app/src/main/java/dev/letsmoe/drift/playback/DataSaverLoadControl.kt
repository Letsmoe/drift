package dev.letsmoe.drift.playback

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl

/** How much audio data saver keeps buffered ahead of the playing position; ExoPlayer's default is 50 seconds. */
const val DATA_SAVER_MAX_BUFFER_MS = 15_000L

private const val MICROS_PER_MILLI = 1_000L

/** Whether loading may go on, given how much is already buffered. Pure, so it can be unit tested. */
fun mayBufferMore(bufferedDurationUs: Long, dataSaver: Boolean): Boolean {
    if (!dataSaver) {
        return true
    }
    return bufferedDurationUs < DATA_SAVER_MAX_BUFFER_MS * MICROS_PER_MILLI
}

/**
 * ExoPlayer's default load control, except that it stops reading ahead after
 * [DATA_SAVER_MAX_BUFFER_MS] while data saver is on. [isDataSaver] is asked on every decision, so
 * the setting takes effect on the player that is already playing: a song that is skipped has
 * then fetched at most 15 seconds beyond where it was left. Everything else is the default's.
 */
// A subclass, not `LoadControl by delegate`: Kotlin delegation skips the interface's Java default
// methods, so ExoPlayer's PlayerId calls fell through to legacy overloads that throw.
@androidx.annotation.OptIn(UnstableApi::class)
class DataSaverLoadControl(private val isDataSaver: () -> Boolean) : DefaultLoadControl() {
    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
        if (!mayBufferMore(parameters.bufferedDurationUs, isDataSaver())) {
            return false
        }
        return super.shouldContinueLoading(parameters)
    }
}
