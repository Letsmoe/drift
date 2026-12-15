package dev.letsmoe.drift.ui.screens.downloads

import dev.letsmoe.drift.core.model.Album
import dev.letsmoe.drift.core.model.CollectionKind
import dev.letsmoe.drift.core.model.DownloadCollection
import dev.letsmoe.drift.core.model.Item
import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.PlaylistSummary
import dev.letsmoe.drift.core.model.Thumbnail
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.library.PlaylistMembership
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadCollectionCoverTest {
    private fun cover(name: String) = listOf(Thumbnail(url = "https://covers/$name"))

    private fun track(videoId: String, albumId: String = "") =
        Track(videoId = videoId, album = Album(id = albumId), thumbnails = cover(videoId))

    private fun collection(kind: CollectionKind, id: String) = DownloadCollection(kind = kind, id = id)

    @Test
    fun albumUsesTheSavedAlbumCoverFirst() {
        val sources = CoverSources(
            downloadedTracks = listOf(track("t1", albumId = "album-1")),
            savedItems = listOf(Item(kind = ItemKind.Album, id = "album-1", thumbnails = cover("saved"))),
        )

        val result = resolveCollectionCover(collection(CollectionKind.Album, "album-1"), sources)

        assertEquals(CollectionCover.Single(cover("saved")), result)
    }

    @Test
    fun albumFallsBackToADownloadedTrackOfThatAlbum() {
        val sources = CoverSources(downloadedTracks = listOf(track("other"), track("t1", albumId = "album-1")))

        val result = resolveCollectionCover(collection(CollectionKind.Album, "album-1"), sources)

        assertEquals(CollectionCover.Single(cover("t1")), result)
    }

    @Test
    fun unknownAlbumIsAPlaceholder() {
        val result = resolveCollectionCover(collection(CollectionKind.Album, "album-1"), CoverSources())

        assertEquals(CollectionCover.Placeholder, result)
    }

    @Test
    fun playlistMatchesSavedPlaylistsWithOrWithoutTheBrowsePrefix() {
        val sources = CoverSources(
            savedItems = listOf(Item(kind = ItemKind.Playlist, id = "VLPL123", thumbnails = cover("playlist"))),
        )

        val result = resolveCollectionCover(collection(CollectionKind.Playlist, "PL123"), sources)

        assertEquals(CollectionCover.Single(cover("playlist")), result)
    }

    @Test
    fun likesWithFourCoversMakeAMosaic() {
        val tracks = (1..5).map { number -> track("t$number") }
        val sources = CoverSources(downloadedTracks = tracks, likedVideoIds = setOf("t1", "t2", "t3", "t4", "t5"))

        val result = resolveCollectionCover(collection(CollectionKind.Likes, "liked"), sources)

        assertEquals(CollectionCover.Mosaic(tracks.take(4).map { track -> track.thumbnails }), result)
    }

    @Test
    fun likesWithFewerCoversShowTheFirstOne() {
        val sources = CoverSources(
            downloadedTracks = listOf(track("t1"), track("t2")),
            likedVideoIds = setOf("t2"),
        )

        val result = resolveCollectionCover(collection(CollectionKind.Likes, "liked"), sources)

        assertEquals(CollectionCover.Single(cover("t2")), result)
    }

    @Test
    fun localPlaylistUsesItsDownloadedSongsBeforeItsOwnCover() {
        val sources = CoverSources(
            downloadedTracks = listOf(track("t1"), track("t2")),
            membership = PlaylistMembership(mapOf("mine" to setOf("t2"))),
            localPlaylists = listOf(PlaylistSummary(id = "mine", thumbnails = cover("own"))),
        )

        val result = resolveCollectionCover(collection(CollectionKind.LocalPlaylist, "mine"), sources)

        assertEquals(CollectionCover.Single(cover("t2")), result)
    }

    @Test
    fun localPlaylistFallsBackToItsOwnCover() {
        val sources = CoverSources(localPlaylists = listOf(PlaylistSummary(id = "mine", thumbnails = cover("own"))))

        val result = resolveCollectionCover(collection(CollectionKind.LocalPlaylist, "mine"), sources)

        assertEquals(CollectionCover.Single(cover("own")), result)
    }

    @Test
    fun smartDownloadsAlwaysDrawTheirOwnTile() {
        val result = resolveCollectionCover(collection(CollectionKind.Smart, "smart"), CoverSources())

        assertEquals(CollectionCover.Placeholder, result)
    }
}
