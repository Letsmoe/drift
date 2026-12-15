package dev.letsmoe.drift.auto

import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.core.model.bestFor

private const val ARTWORK_TARGET_PIXELS = 256
private const val ITEM_SEPARATOR = '|'

/**
 * The browse tree the system's media resumption asks for (a root flagged "recent"): one folder
 * holding the song the queue stands on, which the system shows as the last played song. Its ids are
 * outside [BrowseIds], because playing it continues the queue instead of starting a list.
 */
object ResumptionBrowse {
    const val ROOT_ID = "resume"
    private const val ITEM_PREFIX = ROOT_ID + ITEM_SEPARATOR

    fun rootNode(): BrowseNode = BrowseNode(mediaId = ROOT_ID, title = "Drift", isBrowsable = true)

    fun itemNode(track: Track): BrowseNode {
        return BrowseNode(
            mediaId = ITEM_PREFIX + track.videoId,
            title = track.title,
            subtitle = track.artistNames,
            artworkUrl = artworkOf(track),
            isPlayable = true,
            isSong = true,
            albumTitle = track.album?.name,
            durationSeconds = track.durationSeconds,
        )
    }

    /** The folder's children: the song to resume, or nothing while the queue is empty. */
    fun children(currentTrack: Track?): List<BrowseNode> {
        if (currentTrack == null) {
            return emptyList()
        }
        return listOf(itemNode(currentTrack))
    }

    fun isItemId(mediaId: String): Boolean = mediaId.startsWith(ITEM_PREFIX)

    private fun artworkOf(track: Track): String? {
        val thumbnail = track.thumbnails.bestFor(ARTWORK_TARGET_PIXELS)
        if (thumbnail == null || thumbnail.url.isEmpty()) {
            return null
        }
        return thumbnail.url
    }
}
