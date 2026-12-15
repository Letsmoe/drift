package dev.letsmoe.drift.playback.party

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build

private const val MILLIS_PER_SECOND = 1000.0
private const val DEFAULT_SAMPLE_RATE = 48_000

/**
 * What the platform says about the phone's audio output: where the sound goes (speaker, wired,
 * Bluetooth), and how long a started player takes to be heard. Media3 does not expose the output
 * latency, so it is read the way ExoPlayer reads it for itself: from a throwaway AudioTrack, with the
 * hidden `getLatency()` through reflection, and from the audio server's buffer size when that fails.
 */
class OutputProbe(context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    /** The route media is most likely heard on: Bluetooth first, then a wired or USB device, else the speaker. */
    fun route(): OutputRoute {
        val types = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { device -> device.type }
        return routeOf(types)
    }

    /** The delay between starting the player and sound at the phone's own output, in milliseconds. */
    fun hardwareLatencyMillis(): Double {
        val sampleRate = sampleRate()
        val framesPerBuffer = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.toIntOrNull()
        val probe = reportedLatency(sampleRate)
        return estimateHardwareLatencyMillis(probe?.first, probe?.second ?: 0.0, framesPerBuffer ?: 0, sampleRate)
    }

    private fun sampleRate(): Int {
        val reported = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()
        if (reported == null || reported <= 0) {
            return DEFAULT_SAMPLE_RATE
        }
        return reported
    }

    // The latency AudioTrack reports and the length of its buffer, both in milliseconds; null when it cannot be read.
    private fun reportedLatency(sampleRate: Int): Pair<Double, Double>? {
        val bufferBytes = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        if (bufferBytes <= 0) {
            return null
        }
        val track = AudioTrack.Builder()
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build(),
            )
            .setBufferSizeInBytes(bufferBytes)
            .build()
        try {
            val latency = readLatency(track)
            if (latency == null) {
                return null
            }
            return Pair(latency, track.bufferSizeInFrames * MILLIS_PER_SECOND / sampleRate)
        } finally {
            track.release()
        }
    }

    private fun readLatency(track: AudioTrack): Double? {
        try {
            val method = AudioTrack::class.java.getMethod("getLatency")
            val latency = method.invoke(track) as Int
            return latency.toDouble()
        } catch (error: ReflectiveOperationException) {
            return null
        } catch (error: SecurityException) {
            return null
        }
    }
}

/** The route of the first device that tells where media goes, by what is usually the user's choice. */
internal fun routeOf(deviceTypes: List<Int>): OutputRoute {
    if (deviceTypes.contains(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)) {
        return OutputRoute.BluetoothA2dp
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && deviceTypes.any(::isLowEnergyAudio)) {
        return OutputRoute.BluetoothLe
    }
    if (deviceTypes.any { type -> type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || type == AudioDeviceInfo.TYPE_WIRED_HEADSET }) {
        return OutputRoute.Wired
    }
    if (deviceTypes.any { type -> type == AudioDeviceInfo.TYPE_USB_DEVICE || type == AudioDeviceInfo.TYPE_USB_HEADSET }) {
        return OutputRoute.Usb
    }
    if (deviceTypes.contains(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)) {
        return OutputRoute.Speaker
    }
    return OutputRoute.Other
}

private fun isLowEnergyAudio(type: Int): Boolean =
    type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER
