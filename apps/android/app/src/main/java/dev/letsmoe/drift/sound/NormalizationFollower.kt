package dev.letsmoe.drift.sound

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Gives a player's [SoundProcessor] the loudness gain of the song the player is on, and zero while
 * [isEnabled] is off (call [refresh] when it changes). It follows the player, not the queue, so it
 * holds for every way a song gets there: the queue's own loads, gapless transitions, the party
 * speaker and the second player of a crossfade, which receives the ending song's media item and so
 * takes the same gain.
 *
 * The media item's ID is the video ID (see `buildQueueMediaItem`). A gapless transition switches the
 * gain when the player reports it, which is a moment after the first samples of the new song were
 * already processed; the processor smooths that over.
 */
class NormalizationFollower(
    private val player: Player,
    private val processor: SoundProcessor,
    private val gains: TrackGains,
    private val isEnabled: StateFlow<Boolean>,
    private val scope: CoroutineScope,
) : Player.Listener {
    private var songGainDecibels = 0.0

    fun start() {
        player.addListener(this)
        followItem(player.currentMediaItem)
    }

    fun release() {
        player.removeListener(this)
    }

    /** The switch changed: the song that is playing follows it at once. */
    fun refresh() {
        applyGain()
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        followItem(mediaItem)
    }

    private fun followItem(mediaItem: MediaItem?) {
        val videoId = videoIdOf(mediaItem)
        if (videoId == null) {
            songGainDecibels = 0.0
            applyGain()
            return
        }
        val known = gains.cached(videoId)
        if (known != null) {
            songGainDecibels = known
            applyGain()
            return
        }
        songGainDecibels = 0.0
        applyGain()
        scope.launch { fetchGain(videoId) }
    }

    private fun videoIdOf(mediaItem: MediaItem?): String? {
        if (mediaItem == null || mediaItem.mediaId == MediaItem.DEFAULT_MEDIA_ID) {
            return null
        }
        return mediaItem.mediaId
    }

    private suspend fun fetchGain(videoId: String) {
        val gain = gains.get(videoId)
        if (player.currentMediaItem?.mediaId != videoId) {
            return
        }
        songGainDecibels = gain
        applyGain()
    }

    private fun applyGain() {
        if (isEnabled.value) {
            processor.gainDecibels = songGainDecibels
            return
        }
        processor.gainDecibels = 0.0
    }
}
