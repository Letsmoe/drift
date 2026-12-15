package dev.letsmoe.drift.playback.party

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.PartyDirective
import dev.letsmoe.drift.core.model.PartyLoad
import dev.letsmoe.drift.core.model.PartyObservation
import dev.letsmoe.drift.core.model.PartySelect
import dev.letsmoe.drift.core.model.QueueEntry
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.playback.buildQueueMediaItem
import dev.letsmoe.drift.playback.entryIdOf
import dev.letsmoe.drift.sound.TrackGains
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private const val MILLIS_PER_SECOND = 1000.0
private const val PLAY_KEY = "play"
private const val PAUSE_KEY = "pause"

/**
 * The party speaker's hands on the ExoPlayer: reports what the player does and carries out the
 * core's directives. It decides nothing; every decision is the core's. Called on the main thread.
 */
class PartyPlayerPort(
    private val player: ExoPlayer,
    private val core: DriftCore,
    private val entryOf: (Long) -> QueueEntry?,
    private val gains: TrackGains,
    private val scope: CoroutineScope,
) : Player.Listener {
    private val scheduler = PreciseScheduler()
    private val loading = mutableSetOf<Long>()

    // What the port last asked of playWhenReady; a change that differs from it came from the user or the system.
    private var requestedPlayWhenReady = false

    /** True when the user, or the system (a call, another app's audio), paused the player. */
    var held = false
        private set

    fun attach() {
        requestedPlayWhenReady = player.playWhenReady
        player.addListener(this)
    }

    /**
     * Empties the player. A guest starts the party with nothing of its own in it: its queue's entry
     * IDs count from 1 like the host's, so a song of its own could pass for the host's entry.
     */
    fun clear() {
        scheduler.cancelAll()
        player.stop()
        player.clearMediaItems()
    }

    fun detach() {
        player.removeListener(this)
        scheduler.cancelAll()
        loading.clear()
        player.setPlaybackParameters(PlaybackParameters.DEFAULT)
        held = false
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (playWhenReady == requestedPlayWhenReady) {
            return
        }
        requestedPlayWhenReady = playWhenReady
        held = !playWhenReady
    }

    /** The user pressed play on this phone: it rejoins the schedule. */
    fun unhold() {
        held = false
    }

    /** The user paused this phone: it stays quiet until they press play. */
    fun hold() {
        held = true
        setPlayWhenReady(false)
    }

    fun observe(): PartyObservation {
        val duration = player.duration
        var durationSeconds = 0.0
        if (duration != C.TIME_UNSET) {
            durationSeconds = duration / MILLIS_PER_SECOND
        }
        return PartyObservation(
            entryId = entryIdOf(player.currentMediaItem),
            preloadedEntryId = preloadedEntryId(),
            ready = player.playbackState == Player.STATE_READY,
            playing = player.isPlaying,
            positionSeconds = player.currentPosition / MILLIS_PER_SECOND,
            durationSeconds = durationSeconds,
            held = held,
        )
    }

    /** The song the player holds, for the queue to carry on with when the party speaker ends. */
    fun currentEntryId(): Long = entryIdOf(player.currentMediaItem)

    private fun preloadedEntryId(): Long {
        if (!player.hasNextMediaItem()) {
            return 0
        }
        return entryIdOf(player.getMediaItemAt(player.nextMediaItemIndex))
    }

    fun apply(directive: PartyDirective) {
        directive.load?.let(::load)
        directive.select?.let(::select)
        directive.seekSeconds?.let { seconds -> seekTo(seconds) }
        directive.play?.let { play -> scheduler.schedule(PLAY_KEY, play.inNanos) { startPlaying(play.seekSeconds) } }
        directive.pause?.let { pause -> scheduler.schedule(PAUSE_KEY, pause.inNanos) { stopPlaying(pause.seekSeconds) } }
        if (directive.rate > 0.0) {
            setRate(directive.rate.toFloat())
        }
    }

    private fun load(load: PartyLoad) {
        if (loading.contains(load.entryId)) {
            return
        }
        loading.add(load.entryId)
        scope.launch {
            try {
                val item = itemFor(load)
                putIntoPlayer(item, load)
            } finally {
                loading.remove(load.entryId)
            }
        }
    }

    // The stream URL may point at the host, and finding out takes a request, so this suspends. The
    // song's loudness gain is looked up first so the player has it the moment the song is set.
    private suspend fun itemFor(load: PartyLoad): MediaItem {
        gains.get(load.videoId)
        val url = core.jamPartyStreamUrl(load.videoId)
        var entry = entryOf(load.entryId)
        if (entry == null) {
            entry = QueueEntry(id = load.entryId, track = Track(videoId = load.videoId, title = ""))
        }
        return buildQueueMediaItem(entry, url)
    }

    private fun putIntoPlayer(item: MediaItem, load: PartyLoad) {
        if (load.append) {
            appendBehindCurrent(item)
            return
        }
        scheduler.cancelAll()
        player.setMediaItem(item, (load.startSeconds * MILLIS_PER_SECOND).toLong())
        player.prepare()
        setPlayWhenReady(false)
    }

    // The current song keeps playing; the next one buffers behind it. Only one song waits.
    private fun appendBehindCurrent(item: MediaItem) {
        if (entryIdOf(item) == preloadedEntryId()) {
            return
        }
        if (player.mediaItemCount > player.currentMediaItemIndex + 1) {
            player.removeMediaItems(player.currentMediaItemIndex + 1, player.mediaItemCount)
        }
        player.addMediaItem(item)
    }

    private fun select(selection: PartySelect) {
        val index = indexOfEntry(selection.entryId)
        if (index < 0) {
            return
        }
        scheduler.cancel(PLAY_KEY)
        setPlayWhenReady(false)
        player.seekTo(index, (selection.seekSeconds * MILLIS_PER_SECOND).toLong())
    }

    private fun indexOfEntry(entryId: Long): Int {
        for (index in 0 until player.mediaItemCount) {
            if (entryIdOf(player.getMediaItemAt(index)) == entryId) {
                return index
            }
        }
        return -1
    }

    private fun seekTo(seconds: Double) {
        player.seekTo((seconds * MILLIS_PER_SECOND).toLong())
    }

    private fun startPlaying(seekSeconds: Double?) {
        if (held) {
            return
        }
        if (seekSeconds != null) {
            seekTo(seekSeconds)
        }
        player.prepare()
        setPlayWhenReady(true)
    }

    private fun stopPlaying(seekSeconds: Double?) {
        setPlayWhenReady(false)
        if (seekSeconds != null) {
            seekTo(seekSeconds)
        }
    }

    private fun setPlayWhenReady(playWhenReady: Boolean) {
        requestedPlayWhenReady = playWhenReady
        player.playWhenReady = playWhenReady
    }

    // The pitch stays: a nudge of two percent is a time stretch, not a different key.
    private fun setRate(rate: Float) {
        player.setPlaybackParameters(PlaybackParameters(rate, 1f))
    }
}
