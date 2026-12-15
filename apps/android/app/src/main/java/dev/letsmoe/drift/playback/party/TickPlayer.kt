package dev.letsmoe.drift.playback.party

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTimestamp
import android.media.AudioTrack
import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.JamPartyTick
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val SAMPLE_RATE = 48_000
private const val CHUNK_FRAMES = SAMPLE_RATE / 100
private const val NANOS_PER_MILLI = 1_000_000L
private const val TAIL_MILLIS = 400L

/**
 * The tick test: every phone in the jam clicks at the same scheduled moments, so that people can line
 * the phones up by ear with the offset slider. The clicks are written into an AudioTrack at the frame
 * the track's own timestamp says will reach the output at that moment, so the phone's reported output
 * delay is inside the timing already; what the platform does not report (Bluetooth, the slider) is
 * taken off the target.
 */
class TickPlayer(
    private val core: DriftCore,
    private val extraMillis: () -> Double,
    private val scope: CoroutineScope,
) {
    private var job: Job? = null
    private var lastSequence = 0L

    /** Plays a tick test once per sequence number. */
    fun play(tick: JamPartyTick) {
        if (tick.sequence <= lastSequence || tick.count <= 0) {
            return
        }
        lastSequence = tick.sequence
        job?.cancel()
        job = scope.launch(Dispatchers.IO) { run(tick) }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    private suspend fun run(tick: JamPartyTick) {
        val untilStart = core.jamPartyUntilNanos(tick.atHostNanos)
        val extraNanos = (extraMillis() * NANOS_PER_MILLI).toLong()
        val firstClock = System.nanoTime() + untilStart - extraNanos
        val targets = clickTimes(firstClock, tick.count, tick.intervalMillis)
        val track = buildTrack()
        try {
            track.play()
            writeClicks(track, targets)
        } finally {
            track.release()
        }
    }

    private fun buildTrack(): AudioTrack =
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build(),
            )
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

    // Writes silence up to each click's frame, then the click, until the last click has played.
    private fun writeClicks(track: AudioTrack, targets: List<Long>) {
        val click = renderClick(SAMPLE_RATE)
        val silence = ShortArray(CHUNK_FRAMES)
        val timestamp = AudioTimestamp()
        var written = 0L
        var nextClick = 0
        val endNanos = targets.last() + TAIL_MILLIS * NANOS_PER_MILLI
        while (System.nanoTime() < endNanos) {
            val hasTimestamp = track.getTimestamp(timestamp)
            if (hasTimestamp && nextClick < targets.size) {
                val clickFrame = clickFrameFor(targets[nextClick], timestamp.framePosition, timestamp.nanoTime, SAMPLE_RATE)
                val gap = clickFrame - written
                if (gap <= CHUNK_FRAMES) {
                    written += writeFully(track, silence, gap.coerceAtLeast(0).toInt())
                    written += writeFully(track, click, click.size)
                    nextClick++
                    continue
                }
            }
            written += writeFully(track, silence, CHUNK_FRAMES)
        }
    }

    // Writes the first [count] samples; count never exceeds the array.
    private fun writeFully(track: AudioTrack, samples: ShortArray, count: Int): Int {
        var done = 0
        while (done < count) {
            val result = track.write(samples, done, count - done)
            if (result <= 0) {
                return done
            }
            done += result
        }
        return done
    }
}
