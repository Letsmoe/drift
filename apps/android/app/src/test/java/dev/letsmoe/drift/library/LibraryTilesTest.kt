package dev.letsmoe.drift.library

import dev.letsmoe.drift.core.model.DownloadSummary
import dev.letsmoe.drift.core.model.JamMember
import dev.letsmoe.drift.core.model.JamRole
import dev.letsmoe.drift.core.model.JamState
import dev.letsmoe.drift.importing.ImportState
import dev.letsmoe.drift.importing.ImportStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private val Host = JamMember(id = "h", name = "Hanna", host = true, online = true)
private val Mia = JamMember(id = "m", name = "Mia", online = true)

class LibraryTilesTest {
    @Test
    fun sixTilesInReadingOrder() {
        val tiles = libraryTiles(likedCount = 12, downloads = DownloadSummary(), jam = JamState.Idle)
        val kinds = tiles.map { tile -> tile.kind }
        assertEquals(
            listOf(
                LibraryTileKind.LikedSongs,
                LibraryTileKind.Downloads,
                LibraryTileKind.History,
                LibraryTileKind.Recap,
                LibraryTileKind.Jam,
                LibraryTileKind.SmartPlaylists,
            ),
            kinds,
        )
    }

    @Test
    fun likedSubtitleCountsSongs() {
        assertEquals("Songs you heart", likedTileSubtitle(0))
        assertEquals("1 song", likedTileSubtitle(1))
        assertEquals("1,284 songs", likedTileSubtitle(1284))
    }

    @Test
    fun downloadsSubtitleFollowsTheQueue() {
        assertEquals("Play offline", downloadsTileSubtitle(DownloadSummary()))
        assertEquals("42 on device", downloadsTileSubtitle(DownloadSummary(done = 42)))
        assertEquals("Downloading 5", downloadsTileSubtitle(DownloadSummary(queued = 3, downloading = 2)))
        assertEquals("Paused", downloadsTileSubtitle(DownloadSummary(queued = 3, paused = true)))
        assertEquals("Waiting for Wi-Fi", downloadsTileSubtitle(DownloadSummary(queued = 3, blocked = true)))
        assertEquals("2 failed", downloadsTileSubtitle(DownloadSummary(failed = 2, done = 9)))
    }

    @Test
    fun downloadsTileIsLiveOnlyWhileSomethingMoves() {
        val busy = DownloadSummary(downloading = 1)
        val paused = DownloadSummary(downloading = 1, paused = true)
        assertTrue(downloadsTile(busy).isLive)
        assertFalse(downloadsTile(paused).isLive)
        assertFalse(downloadsTile(DownloadSummary(done = 3)).isLive)
    }

    @Test
    fun jamTileShowsTheLiveState() {
        assertEquals("Share a queue", jamTileSubtitle(JamState.Idle))
        assertFalse(jamTile(JamState.Idle).isLive)

        val hosting = JamState(role = JamRole.Host, self = Host, members = listOf(Host))
        assertEquals("Your jam", jamTileTitle(hosting))
        assertEquals("Nobody yet", jamTileSubtitle(hosting))
        assertTrue(jamTile(hosting).isLive)
        assertEquals("1 guest", jamTileSubtitle(hosting.copy(members = listOf(Host, Mia))))
        assertEquals("2 waiting", jamTileSubtitle(hosting.copy(requests = listOf(Mia, Mia))))

        val guest = JamState(role = JamRole.Guest, self = Mia, members = listOf(Host, Mia))
        assertEquals("You are in one", jamTileSubtitle(guest))
    }

    @Test
    fun runningAndFinishedImportsGetAStatusCard() {
        assertTrue(showsImportStatus(ImportState(step = ImportStep.Running)))
        assertTrue(showsImportStatus(ImportState(step = ImportStep.Done)))
        assertFalse(showsImportStatus(ImportState(step = ImportStep.Source)))
    }

    @Test
    fun moreRowLeavesOutWhatHasItsOwnCard() {
        val idle = ImportState()
        val labels = libraryMoreEntries(unseenReleaseCount = 0, importState = idle).map { entry -> entry.label }
        assertEquals(listOf("New releases", "Era radio", "Import"), labels)

        val running = ImportState(step = ImportStep.Running)
        val withCards = libraryMoreEntries(unseenReleaseCount = 4, importState = running).map { entry -> entry.kind }
        assertEquals(listOf(LibraryMoreKind.EraRadio), withCards)
    }

    @Test
    fun releasesBannerNamesTheCount() {
        assertTrue(showsReleasesBanner(1))
        assertFalse(showsReleasesBanner(0))
        assertEquals("1 new release from artists you follow", releasesBannerSubtitle(1))
        assertEquals("3 new releases from artists you follow", releasesBannerSubtitle(3))
    }

    private fun downloadsTile(summary: DownloadSummary): LibraryTile {
        return libraryTiles(0, summary, JamState.Idle).first { tile -> tile.kind == LibraryTileKind.Downloads }
    }

    private fun jamTile(jam: JamState): LibraryTile {
        return libraryTiles(0, DownloadSummary(), jam).first { tile -> tile.kind == LibraryTileKind.Jam }
    }
}
