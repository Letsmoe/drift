package dev.letsmoe.drift.auto

import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

private const val MILLIS_PER_SECOND = 1000L

fun BrowseNode.toMediaItem(): MediaItem {
    val metadata = MediaMetadata.Builder()
        .setTitle(title)
        .setIsBrowsable(isBrowsable)
        .setIsPlayable(isPlayable)
    if (isSong) {
        metadata.setArtist(subtitle)
        metadata.setAlbumTitle(albumTitle)
        metadata.setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
        metadata.setDurationMs(durationSeconds * MILLIS_PER_SECOND)
    } else {
        metadata.setSubtitle(subtitle)
        metadata.setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
    }
    if (artworkUrl != null) {
        metadata.setArtworkUri(artworkUrl.toUri())
    }
    return MediaItem.Builder()
        .setMediaId(mediaId)
        .setMediaMetadata(metadata.build())
        .build()
}
