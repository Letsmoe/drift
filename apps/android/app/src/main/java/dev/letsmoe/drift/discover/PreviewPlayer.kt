package dev.letsmoe.drift.discover

import android.content.Context
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import dev.letsmoe.drift.core.model.PreviewSegment
import dev.letsmoe.drift.core.model.Track
import androidx.media3.common.util.UnstableApi
import dev.letsmoe.drift.playback.CrossfadePlanner
import dev.letsmoe.drift.playback.DataSaverLoadControl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val FADE_MS = 350L
private const val FADE_STEP_MS = 16L
private const val TICK_MS = 100L

// A preview this close to its start has not really begun, so moving the window still sounds right.
private const val JUST_STARTED_MS = 1_500L
private const val LOG_TAG = "PreviewPlayer"

/** What the preview that is playing (or paused) looks like right now. */
data class PreviewPlayback(
    val videoId: String? = null,
    /** Position in the track, not in the preview: lyrics and the ring both read it against [window]. */
    val positionMs: Long = 0,
    val window: PreviewWindow? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val hasFailed: Boolean = false,
)

/**
 * Plays Discover's previews on two players of its own, apart from the media session: the queue's
 * player, its notification and its play history stay untouched, and a preview never counts as a
 * play. One slot plays the page on screen while the other holds the next page, buffered and
 * paused at its start, so a swipe only has to start it. Swiping cross-fades between the slots.
 * Everything runs on the main thread; [open] before use and [close] when Discover is left.
 */
class PreviewPlayer(
    context: Context,
    private val streamUrl: (videoId: String) -> String,
    private val scope: CoroutineScope,
    /** While true the next preview is not buffered ahead and the players read ahead less. */
    private val isDataSaver: () -> Boolean = { false },
) {
    private class Slot(val player: ExoPlayer) {
        var videoId: String? = null
        var segment: PreviewSegment = PreviewSegment()
        var window = PreviewWindow(0, 0)
        var hasFailed = false
    }

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val slots = mutableListOf<Slot>()
    private var activeSlot: Slot? = null
    private var fadeJob: Job? = null
    private var tickJob: Job? = null
    private var hasFocus = false
    private var resumeOnFocusGain = false

    private val mutablePlayback = MutableStateFlow(PreviewPlayback())
    val playback: StateFlow<PreviewPlayback> = mutablePlayback.asStateFlow()

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                .build(),
        )
        .setOnAudioFocusChangeListener { change -> onFocusChange(change) }
        .build()

    fun open() {
        if (slots.isNotEmpty()) {
            return
        }
        repeat(SLOT_COUNT) { slots.add(buildSlot()) }
        tickJob = scope.launch {
            while (true) {
                delay(TICK_MS)
                tick()
            }
        }
    }

    /** Stops everything, gives the audio focus back and frees both players. */
    fun close() {
        tickJob?.cancel()
        fadeJob?.cancel()
        tickJob = null
        fadeJob = null
        abandonFocus()
        for (slot in slots) {
            slot.player.release()
        }
        slots.clear()
        activeSlot = null
        mutablePlayback.value = PreviewPlayback()
    }

    /** Buffers [track] on the idle slot, paused at the start of [segment], so [play] can start it at once. */
    fun prepare(track: Track, segment: PreviewSegment) {
        if (slots.isEmpty() || slotHolding(track.videoId) != null || isDataSaver()) {
            return
        }
        val slot = idleSlot()
        if (slot == null) {
            return
        }
        load(slot, track, segment)
    }

    /** Fades [track] in at the start of [segment] and the preview that was playing out. */
    fun play(track: Track, segment: PreviewSegment) {
        if (slots.isEmpty()) {
            return
        }
        val held = slotHolding(track.videoId)
        if (held != null && held === activeSlot) {
            resume()
            return
        }
        val incoming = held ?: idleSlot()
        if (incoming == null) {
            return
        }
        if (held == null) {
            load(incoming, track, segment)
        } else {
            incoming.player.seekTo(incoming.window.startMs)
        }
        val outgoing = activeSlot
        activeSlot = incoming
        requestFocus()
        incoming.player.volume = 0f
        incoming.player.playWhenReady = true
        startFade(incoming, outgoing)
        publish()
    }

    fun pause() {
        resumeOnFocusGain = false
        for (slot in slots) {
            slot.player.playWhenReady = false
        }
        publish()
    }

    fun resume() {
        val slot = activeSlot
        if (slot == null || !requestFocus()) {
            return
        }
        slot.player.playWhenReady = true
        publish()
    }

    /** Pauses the preview that is on screen and drops what was prepared behind it. */
    fun stopPreparedPage() {
        val active = activeSlot
        for (slot in slots) {
            if (slot !== active) {
                silence(slot)
            }
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun buildSlot(): Slot {
        val player = ExoPlayer.Builder(appContext)
            .setLoadControl(DataSaverLoadControl(isDataSaver))
            .setAudioAttributes(musicAttributes(), false)
            .setHandleAudioBecomingNoisy(true)
            .build()
        val slot = Slot(player)
        player.addListener(slotListener(slot))
        return slot
    }

    private fun musicAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

    private fun slotListener(slot: Slot) = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                fitWindowToStream(slot)
            }
            publish()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            publish()
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.w(LOG_TAG, "preview of ${slot.videoId} failed", error)
            slot.hasFailed = true
            publish()
        }
    }

    // The core picked the window from the catalog's duration; the stream may be shorter.
    private fun fitWindowToStream(slot: Slot) {
        val duration = slot.player.duration
        if (duration == C.TIME_UNSET) {
            return
        }
        val fitted = previewWindowOf(slot.segment, duration)
        if (fitted == slot.window) {
            return
        }
        val wasAtStart = slot.player.currentPosition <= slot.window.startMs + JUST_STARTED_MS
        slot.window = fitted
        if (wasAtStart) {
            slot.player.seekTo(fitted.startMs)
        }
    }

    private fun load(slot: Slot, track: Track, segment: PreviewSegment) {
        slot.videoId = track.videoId
        slot.segment = segment
        slot.window = previewWindowOf(segment, durationMs = null)
        slot.hasFailed = false
        slot.player.volume = 1f
        slot.player.playWhenReady = false
        slot.player.setMediaItem(MediaItem.fromUri(streamUrl(track.videoId)), slot.window.startMs)
        slot.player.prepare()
    }

    private fun silence(slot: Slot) {
        slot.player.playWhenReady = false
        slot.player.clearMediaItems()
        slot.videoId = null
        slot.hasFailed = false
        slot.player.volume = 1f
    }

    private fun slotHolding(videoId: String): Slot? = slots.firstOrNull { slot -> slot.videoId == videoId }

    private fun idleSlot(): Slot? = slots.firstOrNull { slot -> slot !== activeSlot }

    // Equal-power ramp, like the queue's crossfade; a slot that is already part-way keeps its volume.
    private fun startFade(incoming: Slot, outgoing: Slot?) {
        fadeJob?.cancel()
        val incomingStart = incoming.player.volume
        val outgoingStart = outgoing?.player?.volume ?: 0f
        fadeJob = scope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            while (true) {
                val progress = CrossfadePlanner.progress(SystemClock.elapsedRealtime() - startedAt, FADE_MS)
                incoming.player.volume = maxOf(incomingStart, CrossfadePlanner.incomingVolume(progress))
                outgoing?.player?.volume = minOf(outgoingStart, CrossfadePlanner.outgoingVolume(progress))
                if (progress >= 1f) {
                    break
                }
                delay(FADE_STEP_MS)
            }
            if (outgoing != null && outgoing !== activeSlot) {
                silence(outgoing)
            }
        }
    }

    private fun tick() {
        val slot = activeSlot
        if (slot != null && slot.player.isPlaying && hasReachedEnd(slot.player.currentPosition, slot.window)) {
            slot.player.seekTo(slot.window.startMs)
        }
        publish()
    }

    private fun publish() {
        val slot = activeSlot
        if (slot == null) {
            mutablePlayback.value = PreviewPlayback()
            return
        }
        val state = slot.player.playbackState
        mutablePlayback.value = PreviewPlayback(
            videoId = slot.videoId,
            positionMs = slot.player.currentPosition,
            window = slot.window,
            isPlaying = slot.player.playWhenReady && state == Player.STATE_READY,
            isBuffering = slot.player.playWhenReady && state == Player.STATE_BUFFERING,
            hasFailed = slot.hasFailed,
        )
    }

    private fun requestFocus(): Boolean {
        if (hasFocus) {
            return true
        }
        hasFocus = audioManager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        return hasFocus
    }

    private fun abandonFocus() {
        if (!hasFocus) {
            return
        }
        audioManager.abandonAudioFocusRequest(focusRequest)
        hasFocus = false
    }

    private fun onFocusChange(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasFocus = false
                pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                val wasPlaying = activeSlot?.player?.playWhenReady == true
                pause()
                resumeOnFocusGain = wasPlaying
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    resume()
                }
            }
        }
    }

    private companion object {
        const val SLOT_COUNT = 2
    }
}
