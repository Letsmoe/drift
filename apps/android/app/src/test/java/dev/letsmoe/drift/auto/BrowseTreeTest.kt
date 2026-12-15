package dev.letsmoe.drift.auto

import dev.letsmoe.drift.core.model.AlbumPage
import dev.letsmoe.drift.core.model.Artist
import dev.letsmoe.drift.core.model.HistoryEntry
import dev.letsmoe.drift.core.model.Item
import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.PlaylistSummary
import dev.letsmoe.drift.core.model.RecommendedItem
import dev.letsmoe.drift.core.model.RecommendedRow
import dev.letsmoe.drift.core.model.SavedItem
import dev.letsmoe.drift.core.model.Shelf
import dev.letsmoe.drift.core.model.Thumbnail
import dev.letsmoe.drift.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowseTreeTest {
    private val tree = BrowseTree()
    private val likedFolder = BrowseTarget.Folder(FolderKind.Liked)

    private fun track(videoId: String, thumbnailUrl: String = "") = Track(
        videoId = videoId,
        title = "Title $videoId",
        artists = listOf(Artist("a", "Artist")),
        durationSeconds = 200,
        thumbnails = listOf(Thumbnail(thumbnailUrl, 300, 300)),
    )

    @Test
    fun rootOffersEveryFolderWhenTheCarHasRoom() {
        val ids = tree.rootChildren(Int.MAX_VALUE).map { node -> node.mediaId }

        assertEquals(listOf("home", "liked", "playlists", "downloads", "recent", "albums", "artists"), ids)
        assertTrue(tree.overflowFolders(Int.MAX_VALUE).isEmpty())
    }

    @Test
    fun rootFoldsTheLastFoldersIntoHomeWhenTheCarShowsFourTabs() {
        val ids = tree.rootChildren(4).map { node -> node.mediaId }
        val homeChildren = tree.homeChildren(emptyList(), tree.overflowFolders(4))

        assertEquals(listOf("home", "liked", "playlists", "downloads"), ids)
        assertEquals(listOf("recent", "albums", "artists"), homeChildren.map { node -> node.mediaId })
    }

    @Test
    fun aCarWithFiveTabsKeepsRecentInTheRootAndFoldsAlbumsAndArtists() {
        assertEquals(5, tree.rootChildren(5).size)
        assertEquals(listOf(FolderKind.Albums, FolderKind.Artists), tree.overflowFolders(5))
    }

    @Test
    fun everyFolderIsInTheRootOrInHomeNeverBoth() {
        for (limit in 1..8) {
            val inRoot = tree.rootChildren(limit).map { node -> node.mediaId }
            val inHome = tree.overflowFolders(limit).map { kind -> BrowseIds.folder(BrowseTarget.Folder(kind)) }

            assertEquals(7, (inRoot + inHome).toSet().size)
            assertEquals(7, (inRoot + inHome).size)
        }
    }

    @Test
    fun homeListsTheFoldedFoldersBeforeItsRows() {
        val rows = listOf(RecommendedRow(key = "r1", title = "Row", items = listOf(RecommendedItem(track("a")))))

        val ids = tree.homeChildren(rows, listOf(FolderKind.Albums)).map { node -> node.mediaId }

        assertEquals(listOf("albums", "row:r1"), ids)
    }

    @Test
    fun albumsAndArtistsAreBrowsableAndPlayableWithTheirCover() {
        val saved = listOf(
            SavedItem(Item(ItemKind.Album, "MPREb_1", "Album One", "Artist", listOf(Thumbnail("https://img/1", 300, 300)))),
            SavedItem(Item(ItemKind.Artist, "UC1", "Artist One", "Artist")),
            SavedItem(Item(ItemKind.Podcast, "P1", "Show")),
        )

        val albums = tree.albumNodes(saved)
        val artists = tree.artistNodes(saved)

        assertEquals(listOf("album:MPREb_1"), albums.map { node -> node.mediaId })
        assertEquals("https://img/1", albums.single().artworkUrl)
        assertEquals("Artist", albums.single().subtitle)
        assertEquals(listOf("artist:UC1"), artists.map { node -> node.mediaId })
        assertTrue((albums + artists).all { node -> node.isBrowsable && node.isPlayable && !node.isSong })
    }

    @Test
    fun savedFoldersNeverListMoreThanTheLimitNorRepeatAnItem() {
        val saved = (1..MAX_ITEMS_PER_FOLDER + 20).map { number -> SavedItem(Item(ItemKind.Album, "a$number", "A$number")) }

        assertEquals(MAX_ITEMS_PER_FOLDER, tree.albumNodes(saved).size)
        assertEquals(1, tree.albumNodes(listOf(saved.first(), saved.first())).size)
    }

    @Test
    fun anAlbumsSongsFallBackToTheAlbumCover() {
        val page = AlbumPage(
            id = "MPREb_1",
            thumbnails = listOf(Thumbnail("https://img/album", 500, 500)),
            tracks = listOf(Track(videoId = "a", title = "A"), track("b", "https://img/b")),
        )
        val folder = BrowseTarget.Folder(FolderKind.Album, "MPREb_1")

        val nodes = tree.albumSongNodes(folder, page)

        assertEquals(listOf("album:MPREb_1|a", "album:MPREb_1|b"), nodes.map { node -> node.mediaId })
        assertEquals(listOf("https://img/album", "https://img/b"), nodes.map { node -> node.artworkUrl })
    }

    @Test
    fun playingAnAlbumOrArtistQueuesItsListWithThePhonesContext() {
        val tracks = listOf(track("a"), track("b"))

        assertEquals(PlayRequest(tracks, 0, "album:MPREb_1"), tree.playRequest(BrowseIds.parse("album:MPREb_1")!!, tracks))
        assertEquals(PlayRequest(tracks, 1, "artist:UC1"), tree.playRequest(BrowseIds.parse("artist:UC1|b")!!, tracks))
    }

    @Test
    fun rootNeverOffersFewerThanOneFolder() {
        assertEquals(1, tree.rootChildren(0).size)
    }

    @Test
    fun rootFoldersAreBrowsableAndNotPlayable() {
        assertTrue(tree.rootChildren(Int.MAX_VALUE).all { node -> node.isBrowsable && !node.isPlayable })
    }

    @Test
    fun songNodesCarryTheListTheyCameFromInTheirId() {
        val nodes = tree.songNodes(likedFolder, listOf(track("abc", "https://img/abc")))

        val node = nodes.single()
        assertEquals("liked|abc", node.mediaId)
        assertEquals("Title abc", node.title)
        assertEquals("Artist", node.subtitle)
        assertEquals("https://img/abc", node.artworkUrl)
        assertTrue(node.isPlayable && node.isSong && !node.isBrowsable)
    }

    @Test
    fun songNodeWithoutThumbnailHasNoArtwork() {
        val bare = Track(videoId = "abc", title = "T")

        assertNull(tree.songNode(likedFolder, bare).artworkUrl)
    }

    @Test
    fun foldersNeverListMoreThanTheLimit() {
        val tracks = (1..MAX_ITEMS_PER_FOLDER + 50).map { number -> track("v$number") }

        assertEquals(MAX_ITEMS_PER_FOLDER, tree.songNodes(likedFolder, tracks).size)
    }

    @Test
    fun playlistNodesAreBrowsableAndPlayable() {
        val summaries = listOf(
            PlaylistSummary(id = "p1", name = "Road trip", trackCount = 12),
            PlaylistSummary(id = "p2", name = "One", trackCount = 1),
        )

        val nodes = tree.playlistNodes(summaries)

        assertEquals("playlist:p1", nodes[0].mediaId)
        assertEquals("12 songs", nodes[0].subtitle)
        assertEquals("1 song", nodes[1].subtitle)
        assertTrue(nodes.all { node -> node.isBrowsable && node.isPlayable })
    }

    @Test
    fun rowNodesSkipEmptyRowsAndUseTheFirstCover() {
        val rows = listOf(
            RecommendedRow(key = "r1", title = "Because you listened to X", items = listOf(RecommendedItem(track("a", "https://img/a")))),
            RecommendedRow(key = "r2", title = "Empty"),
        )

        val nodes = tree.rowNodes(rows)

        assertEquals(listOf("row:r1"), nodes.map { node -> node.mediaId })
        assertEquals("https://img/a", nodes.single().artworkUrl)
    }

    @Test
    fun playingASongQueuesItsListFromThatSong() {
        val tracks = listOf(track("a"), track("b"), track("c"))

        val request = tree.playRequest(BrowseIds.parse("liked|b")!!, tracks)

        assertEquals(PlayRequest(tracks, 1, "liked"), request)
    }

    @Test
    fun playingAFolderQueuesItFromTheTop() {
        val tracks = listOf(track("a"), track("b"))

        val request = tree.playRequest(BrowseIds.parse("playlist:p1")!!, tracks)

        assertEquals(PlayRequest(tracks, 0, "library:p1"), request)
    }

    @Test
    fun queueContextsMatchThePhoneUi() {
        assertEquals("downloads", tree.contextOf(BrowseTarget.Folder(FolderKind.Downloads)))
        assertEquals("history", tree.contextOf(BrowseTarget.Folder(FolderKind.Recent)))
        assertEquals("recommend:k", tree.contextOf(BrowseTarget.Folder(FolderKind.Row, "k")))
        assertEquals("search:abba", tree.contextOf(BrowseTarget.Folder(FolderKind.Search, "abba")))
    }

    @Test
    fun aSongThatLeftItsListCannotBePlayed() {
        assertNull(tree.playRequest(BrowseIds.parse("liked|gone")!!, listOf(track("a"))))
    }

    @Test
    fun anEmptyListAndTheRootCannotBePlayed() {
        assertNull(tree.playRequest(BrowseIds.parse("liked")!!, emptyList()))
        assertNull(tree.playRequest(BrowseTarget.Root, listOf(track("a"))))
    }

    @Test
    fun recentSongsKeepTheNewestPlayOfEachSongAndDropEpisodes() {
        val entries = listOf(
            HistoryEntry(playId = 3, track = track("a"), playedAt = "t3"),
            HistoryEntry(playId = 2, track = track("episode"), kind = ItemKind.Episode, playedAt = "t2"),
            HistoryEntry(playId = 1, track = track("a"), playedAt = "t1"),
            HistoryEntry(playId = 0, track = track("b"), playedAt = "t0"),
        )

        assertEquals(listOf("a", "b"), tree.recentSongs(entries).map { song -> song.videoId })
    }

    @Test
    fun searchSongsSkipOtherKindsAndDuplicates() {
        val shelves = listOf(
            Shelf("Top result", listOf(Item(kind = ItemKind.Artist, id = "artist"))),
            Shelf("Songs", listOf(songItem("a"), songItem("b"))),
            Shelf("Videos", listOf(songItem("a"))),
        )

        assertEquals(listOf("a", "b"), tree.songsOfSearch(shelves).map { song -> song.videoId })
        assertEquals("a", tree.topSong(shelves)?.videoId)
    }

    @Test
    fun aSearchWithoutSongsHasNoTopSong() {
        assertNull(tree.topSong(listOf(Shelf("Albums", listOf(Item(kind = ItemKind.Album, id = "x"))))))
    }

    @Test
    fun rowSongsComeFromTheRowWithThatKey() {
        val rows = listOf(
            RecommendedRow(key = "r1", items = listOf(RecommendedItem(track("a")))),
            RecommendedRow(key = "r2", items = listOf(RecommendedItem(track("b")), RecommendedItem(track("c")))),
        )

        assertEquals(listOf("b", "c"), tree.songsOfRow(rows, "r2").map { song -> song.videoId })
        assertTrue(tree.songsOfRow(rows, "missing").isEmpty())
    }

    @Test
    fun pagesSliceTheList() {
        val nodes = (1..5).map { number -> BrowseNode(mediaId = "n$number", title = "N") }

        assertEquals(listOf("n3", "n4"), tree.page(nodes, 1, 2).map { node -> node.mediaId })
        assertEquals(listOf("n5"), tree.page(nodes, 2, 2).map { node -> node.mediaId })
        assertTrue(tree.page(nodes, 3, 2).isEmpty())
        assertEquals(5, tree.page(nodes, 0, Int.MAX_VALUE).size)
        assertTrue(tree.page(nodes, 1, Int.MAX_VALUE).isEmpty())
        assertFalse(tree.page(nodes, 0, 1).isEmpty())
    }

    private fun songItem(videoId: String): Item {
        val song = track(videoId)
        return Item(kind = ItemKind.Song, id = videoId, title = song.title, track = song)
    }
}
