package dev.letsmoe.drift.auto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BrowseIdsTest {
    private fun assertRoundTrip(target: BrowseTarget, mediaId: String) {
        assertEquals(target, BrowseIds.parse(mediaId))
    }

    @Test
    fun parsesTheFixedFolders() {
        assertRoundTrip(BrowseTarget.Root, "root")
        assertRoundTrip(BrowseTarget.Folder(FolderKind.Home), "home")
        assertRoundTrip(BrowseTarget.Folder(FolderKind.Liked), "liked")
        assertRoundTrip(BrowseTarget.Folder(FolderKind.Playlists), "playlists")
        assertRoundTrip(BrowseTarget.Folder(FolderKind.Downloads), "downloads")
        assertRoundTrip(BrowseTarget.Folder(FolderKind.Recent), "recent")
        assertRoundTrip(BrowseTarget.Folder(FolderKind.Albums), "albums")
        assertRoundTrip(BrowseTarget.Folder(FolderKind.Artists), "artists")
    }

    @Test
    fun albumAndArtistFoldersRoundTripWithTheirIds() {
        val album = BrowseTarget.Folder(FolderKind.Album, "MPREb_x1")
        val artist = BrowseTarget.Folder(FolderKind.Artist, "UCabc")

        assertEquals("album:MPREb_x1", BrowseIds.album("MPREb_x1"))
        assertEquals("artist:UCabc", BrowseIds.artist("UCabc"))
        assertEquals(album, BrowseIds.parse(BrowseIds.folder(album)))
        assertEquals(artist, BrowseIds.parse(BrowseIds.folder(artist)))
        assertEquals(BrowseTarget.Song(album, "vid"), BrowseIds.parse(BrowseIds.song(album, "vid")))
        assertEquals(BrowseTarget.Song(artist, "vid"), BrowseIds.parse("artist:UCabc|vid"))
    }

    @Test
    fun foldersWithAnArgumentRoundTrip() {
        val playlist = BrowseTarget.Folder(FolderKind.Playlist, "abc-123")
        val row = BrowseTarget.Folder(FolderKind.Row, "because:artist:UC1")
        val search = BrowseTarget.Folder(FolderKind.Search, "daft punk")

        assertEquals(playlist, BrowseIds.parse(BrowseIds.folder(playlist)))
        assertEquals(row, BrowseIds.parse(BrowseIds.folder(row)))
        assertEquals(search, BrowseIds.parse(BrowseIds.folder(search)))
    }

    @Test
    fun songsRoundTripWithTheirFolder() {
        val folder = BrowseTarget.Folder(FolderKind.Playlist, "abc")

        val mediaId = BrowseIds.song(folder, "dQw4w9WgXcQ")

        assertEquals("playlist:abc|dQw4w9WgXcQ", mediaId)
        assertEquals(BrowseTarget.Song(folder, "dQw4w9WgXcQ"), BrowseIds.parse(mediaId))
    }

    @Test
    fun songsOfASearchKeepTheQueryEvenWhenItHasPunctuation() {
        val folder = BrowseTarget.Folder(FolderKind.Search, BrowseIds.cleanSearchQuery("rock: the best | of"))

        val parsed = BrowseIds.parse(BrowseIds.song(folder, "vid"))

        assertEquals(BrowseTarget.Song(folder, "vid"), parsed)
    }

    @Test
    fun rejectsIdsOutsideTheTree() {
        assertNull(BrowseIds.parse(""))
        assertNull(BrowseIds.parse("unknown"))
        assertNull(BrowseIds.parse("playlist:"))
        assertNull(BrowseIds.parse("album:"))
        assertNull(BrowseIds.parse("artist:"))
        assertNull(BrowseIds.parse("artist:|vid"))
        assertNull(BrowseIds.parse("liked|"))
        assertNull(BrowseIds.parse("nowhere|vid"))
    }
}
