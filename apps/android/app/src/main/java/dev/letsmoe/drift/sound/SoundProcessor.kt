package dev.letsmoe.drift.sound

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val BYTES_PER_PCM_16_SAMPLE = 2
private const val BYTES_PER_PCM_FLOAT_SAMPLE = 4
private const val PCM_16_SCALE = 32_768f

/**
 * The step of an ExoPlayer's audio path where the equaliser and the loudness gain happen, in front
 * of ExoPlayer's own speed processing. Every player has one, all sharing the same [SharedEqualizer].
 * It takes 16-bit and float PCM and leaves any other format alone; it adds no delay, so the party
 * speaker's timing is not touched.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class SoundProcessor(equalizer: SharedEqualizer) : BaseAudioProcessor() {
    private val engine = SoundEngine(equalizer)
    private var encoding = C.ENCODING_INVALID
    private var scratch = FloatArray(0)

    /** Loudness gain of the song playing, in decibels. */
    var gainDecibels: Double
        get() = engine.targetGainDecibels
        set(value) {
            engine.targetGainDecibels = value
        }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val isSupported = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        if (!isSupported || inputAudioFormat.channelCount < 1) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        encoding = inputAudioFormat.encoding
        engine.configure(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        engine.clear()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val byteCount = inputBuffer.remaining()
        if (byteCount == 0) {
            return
        }
        inputBuffer.order(ByteOrder.nativeOrder())
        val output = replaceOutputBuffer(byteCount)
        if (encoding == C.ENCODING_PCM_16BIT) {
            processPcm16(inputBuffer, output, byteCount)
        } else {
            processFloat(inputBuffer, output, byteCount)
        }
        output.flip()
    }

    private fun processPcm16(input: ByteBuffer, output: ByteBuffer, byteCount: Int) {
        val sampleCount = byteCount / BYTES_PER_PCM_16_SAMPLE
        val samples = scratchFor(sampleCount)
        for (index in 0 until sampleCount) {
            samples[index] = input.getShort() / PCM_16_SCALE
        }
        engine.process(samples, sampleCount / inputAudioFormat.channelCount)
        for (index in 0 until sampleCount) {
            output.putShort(toPcm16(samples[index]))
        }
    }

    private fun processFloat(input: ByteBuffer, output: ByteBuffer, byteCount: Int) {
        val sampleCount = byteCount / BYTES_PER_PCM_FLOAT_SAMPLE
        val samples = scratchFor(sampleCount)
        for (index in 0 until sampleCount) {
            samples[index] = input.getFloat()
        }
        engine.process(samples, sampleCount / inputAudioFormat.channelCount)
        for (index in 0 until sampleCount) {
            output.putFloat(samples[index])
        }
    }

    private fun scratchFor(sampleCount: Int): FloatArray {
        if (scratch.size < sampleCount) {
            scratch = FloatArray(sampleCount)
        }
        return scratch
    }

    private fun toPcm16(sample: Float): Short {
        val scaled = Math.round(sample * PCM_16_SCALE)
        return scaled.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }
}
