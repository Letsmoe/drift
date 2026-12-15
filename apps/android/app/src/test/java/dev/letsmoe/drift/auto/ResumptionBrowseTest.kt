package dev.letsmoe.drift.auto

import dev.letsmoe.drift.core.model.Artist
import dev.letsmoe.drift.core.model.Thumbnail
import dev.letsmoe.drift.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResumptionBrowseTest {
    private val track = Track(
        videoId = "abc",
        title = "Last song",
        artists = listOf(Artist("a", "Artist")),
        durationSeconds = 215,
        thumbnails = listOf(Thumbnail("https://img/abc", 300, 300)),
    )

    @Test
    fun theRootIsABrowsableFolder() {
        val root = ResumptionBrowse.rootNode()

        assertEquals(ResumptionBrowse.ROOT_ID, root.mediaId)
        assertTrue(root.isBrowsable)
        assertFalse(root.isPlayable)
    }

    @Test
    fun theFolderHoldsTheCurrentSongWithItsDetails() {
        val nodes = ResumptionBrowse.children(track)

        assertEquals(1, nodes.size)
        val node = nodes.first()
        assertEquals("Last song", node.title)
        assertEquals("Artist", node.subtitle)
        assertEquals("https://img/abc", node.artworkUrl)
        assertEquals(215, node.durationSeconds)
        assertTrue(node.isPlayable && node.isSong)
    }

    @Test
    fun theFolderIsEmptyWhileNothingIsQueued() {
        assertTrue(ResumptionBrowse.children(null).isEmpty())
    }

    @Test
    fun itsIdsAreNotPartOfTheBrowseTree() {
        val itemId = ResumptionBrowse.itemNode(track).mediaId

        assertTrue(ResumptionBrowse.isItemId(itemId))
        assertNull(BrowseIds.parse(itemId))
        assertNull(BrowseIds.parse(ResumptionBrowse.ROOT_ID))
    }

    @Test
    fun treeIdsAreNotTakenForTheResumedSong() {
        assertFalse(ResumptionBrowse.isItemId(BrowseIds.song(BrowseTarget.Folder(FolderKind.Liked), "abc")))
        assertFalse(ResumptionBrowse.isItemId(BrowseIds.RECENT))
    }
}
