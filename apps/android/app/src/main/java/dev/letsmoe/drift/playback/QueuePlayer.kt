package dev.letsmoe.drift.playback

import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dev.letsmoe.drift.playback.party.PartyPlayback

/**
 * The player the MediaSession exposes. ExoPlayer only holds the current entry, so next/previous
 * would normally be unavailable; here they are always advertised and routed to the Go queue.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class QueuePlayer(
    player: Player,
    private val driver: QueuePlaybackDriver,
    private val crossfader: Crossfader,
    private val party: PartyPlayback,
) : ForwardingPlayer(player) {

    override fun getAvailableCommands(): Player.Commands =
        super.getAvailableCommands()
            .buildUpon()
            .addAll(
                COMMAND_SEEK_TO_NEXT,
                COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                COMMAND_SEEK_TO_PREVIOUS,
                COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            )
            .build()

    override fun isCommandAvailable(command: Int): Boolean = availableCommands.contains(command)

    override fun hasNextMediaItem(): Boolean = true

    override fun hasPreviousMediaItem(): Boolean = true

    override fun play() {
        if (party.isActive) {
            party.play()
            return
        }
        driver.play()
    }

    // Controllers (Android Auto) that ask to play a media item are answered through the Go queue in
    // AutoLibraryCallback; the driver loads whatever the queue then holds, so these do nothing.
    override fun setMediaItem(mediaItem: MediaItem) = Unit

    override fun setMediaItem(mediaItem: MediaItem, startPositionMs: Long) = Unit

    override fun setMediaItem(mediaItem: MediaItem, resetPosition: Boolean) = Unit

    override fun setMediaItems(mediaItems: MutableList<MediaItem>) = Unit

    override fun setMediaItems(mediaItems: MutableList<MediaItem>, resetPosition: Boolean) = Unit

    override fun setMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long) = Unit

    // Preparing an empty player would end it, which the driver would take for a finished song.
    override fun prepare() {
        if (mediaItemCount > 0) {
            super.prepare()
        }
    }

    // Pausing, seeking and skipping end a running crossfade at once. In a party speaker they are the
    // host's to schedule for everyone (a guest's pause only quiets its own phone), not the player's.
    override fun pause() {
        if (party.isActive) {
            party.pause()
            return
        }
        crossfader.finish()
        super.pause()
    }

    override fun seekTo(positionMs: Long) {
        if (party.isActive) {
            party.seekTo(positionMs)
            return
        }
        crossfader.finish()
        super.seekTo(positionMs)
    }

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
        if (party.isActive) {
            party.seekTo(positionMs)
            return
        }
        crossfader.finish()
        super.seekTo(mediaItemIndex, positionMs)
    }

    override fun seekBack() {
        if (party.isActive) {
            return
        }
        crossfader.finish()
        super.seekBack()
    }

    override fun seekForward() {
        if (party.isActive) {
            return
        }
        crossfader.finish()
        super.seekForward()
    }

    override fun seekToNext() = skipToNext()

    override fun seekToNextMediaItem() = skipToNext()

    override fun seekToPrevious() = skipToPrevious()

    override fun seekToPreviousMediaItem() = skipToPrevious()

    private fun skipToNext() {
        if (party.isActive) {
            party.skipToNext()
            return
        }
        crossfader.finish()
        driver.skipToNext()
    }

    private fun skipToPrevious() {
        if (party.isActive) {
            party.skipToPrevious()
            return
        }
        crossfader.finish()
        driver.skipToPrevious()
    }
}
