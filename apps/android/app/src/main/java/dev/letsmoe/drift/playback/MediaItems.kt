package dev.letsmoe.drift.playback

import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import dev.letsmoe.drift.core.model.QueueEntry
import dev.letsmoe.drift.core.model.bestFor

private const val ARTWORK_TARGET_PIXELS = 544

/**
 * The player's media item for a queue entry, playing from [streamUrl]. Its tag is the entry's ID, so
 * the party speaker can tell which entry the player holds.
 */
fun buildQueueMediaItem(entry: QueueEntry, streamUrl: String): MediaItem {
    val track = entry.track
    val artworkUrl = track.thumbnails.bestFor(ARTWORK_TARGET_PIXELS)?.url
    val metadata = MediaMetadata.Builder()
        .setTitle(track.title)
        .setArtist(track.artistNames)
        .setAlbumTitle(track.album?.name)
        .setDurationMs(track.durationSeconds * 1000L)
        .setIsPlayable(true)
    if (artworkUrl != null) {
        metadata.setArtworkUri(artworkUrl.toUri())
    }
    return MediaItem.Builder()
        .setMediaId(track.videoId)
        .setUri(streamUrl)
        .setTag(entry.id)
        .setMediaMetadata(metadata.build())
        .build()
}

/** The queue entry a media item was built for, or null for an item that carries none. */
fun entryIdOf(item: MediaItem?): Long {
    if (item == null) {
        return 0
    }
    val tag = item.localConfiguration?.tag
    if (tag is Long) {
        return tag
    }
    return 0
}
