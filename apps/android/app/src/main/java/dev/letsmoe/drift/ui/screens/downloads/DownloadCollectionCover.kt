package dev.letsmoe.drift.ui.screens.downloads

import dev.letsmoe.drift.core.model.CollectionKind
import dev.letsmoe.drift.core.model.DownloadCollection
import dev.letsmoe.drift.core.model.Item
import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.PlaylistSummary
import dev.letsmoe.drift.core.model.SmartPlaylistSummary
import dev.letsmoe.drift.core.model.Thumbnail
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.library.PlaylistMembership

/** The artwork of a collection card. The core stores no cover for a collection, so it is looked up. */
sealed interface CollectionCover {
    data class Single(val thumbnails: List<Thumbnail>) : CollectionCover

    /** Four covers shown as a 2x2 grid. */
    data class Mosaic(val covers: List<List<Thumbnail>>) : CollectionCover

    /** Nothing to show; the card draws a tile for the kind of collection. */
    data object Placeholder : CollectionCover
}

/** Where the covers come from: the library's own lists, which are all read from the device. */
data class CoverSources(
    val downloadedTracks: List<Track> = emptyList(),
    val likedVideoIds: Set<String> = emptySet(),
    val savedItems: List<Item> = emptyList(),
    val membership: PlaylistMembership = PlaylistMembership(),
    val localPlaylists: List<PlaylistSummary> = emptyList(),
    val smartPlaylists: List<SmartPlaylistSummary> = emptyList(),
)

private const val MOSAIC_CELLS = 4
private const val PLAYLIST_BROWSE_PREFIX = "VL"

fun resolveCollectionCover(collection: DownloadCollection, sources: CoverSources): CollectionCover {
    return when (collection.kind) {
        CollectionKind.Album -> albumCover(collection.id, sources)
        CollectionKind.Playlist -> savedItemCover(ItemKind.Playlist, collection.id, sources)
        CollectionKind.LocalPlaylist -> localPlaylistCover(collection.id, sources)
        CollectionKind.Likes -> likedCover(sources)
        CollectionKind.SmartPlaylist -> smartPlaylistCover(collection.id, sources)
        CollectionKind.Smart -> CollectionCover.Placeholder
    }
}

private fun likedCover(sources: CoverSources): CollectionCover =
    mosaicOf(sources.downloadedTracks.filter { track -> track.videoId in sources.likedVideoIds })

private fun albumCover(albumId: String, sources: CoverSources): CollectionCover {
    val saved = savedItemCover(ItemKind.Album, albumId, sources)
    if (saved != CollectionCover.Placeholder) {
        return saved
    }
    val track = sources.downloadedTracks.firstOrNull { candidate ->
        candidate.album?.id == albumId && candidate.thumbnails.isNotEmpty()
    }
    if (track == null) {
        return CollectionCover.Placeholder
    }
    return CollectionCover.Single(track.thumbnails)
}

private fun savedItemCover(kind: ItemKind, id: String, sources: CoverSources): CollectionCover {
    val wantedId = id.removePrefix(PLAYLIST_BROWSE_PREFIX)
    val item = sources.savedItems.firstOrNull { candidate ->
        candidate.kind == kind && candidate.id.removePrefix(PLAYLIST_BROWSE_PREFIX) == wantedId
    }
    if (item == null || item.thumbnails.isEmpty()) {
        return CollectionCover.Placeholder
    }
    return CollectionCover.Single(item.thumbnails)
}

private fun localPlaylistCover(playlistId: String, sources: CoverSources): CollectionCover {
    val videoIds = sources.membership.videoIdsByPlaylist[playlistId].orEmpty()
    val mosaic = mosaicOf(sources.downloadedTracks.filter { track -> track.videoId in videoIds })
    if (mosaic != CollectionCover.Placeholder) {
        return mosaic
    }
    val summary = sources.localPlaylists.firstOrNull { candidate -> candidate.id == playlistId }
    if (summary == null || summary.thumbnails.isEmpty()) {
        return CollectionCover.Placeholder
    }
    return CollectionCover.Single(summary.thumbnails)
}

private fun smartPlaylistCover(playlistId: String, sources: CoverSources): CollectionCover {
    val summary = sources.smartPlaylists.firstOrNull { candidate -> candidate.id == playlistId }
    if (summary == null || summary.thumbnails.isEmpty()) {
        return CollectionCover.Placeholder
    }
    return CollectionCover.Single(summary.thumbnails)
}

/** A 2x2 grid of distinct covers; fewer than four covers show the first one alone. */
private fun mosaicOf(tracks: List<Track>): CollectionCover {
    val covers = tracks
        .map { track -> track.thumbnails }
        .filter { thumbnails -> thumbnails.isNotEmpty() }
        .distinctBy { thumbnails -> thumbnails.first().url }
    if (covers.isEmpty()) {
        return CollectionCover.Placeholder
    }
    if (covers.size < MOSAIC_CELLS) {
        return CollectionCover.Single(covers.first())
    }
    return CollectionCover.Mosaic(covers.take(MOSAIC_CELLS))
}
