package dev.letsmoe.drift.downloads

import dev.letsmoe.drift.core.DriftJson
import dev.letsmoe.drift.core.model.DownloadLocationStatus
import dev.letsmoe.drift.core.model.DownloadPlace
import dev.letsmoe.drift.ui.screens.settings.MUSIC_FOLDER_DESCRIPTION
import dev.letsmoe.drift.ui.screens.settings.moveProgressText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadLocationTest {
    @Test
    fun aFileIsPutBelowMusicSlashDrift() {
        val relativePath = "Sub Focus/Portals/Ray Of Sun.opus"

        assertEquals("Music/Drift/Sub Focus/Portals/", SharedMusicFolder.folderOf(relativePath))
        assertEquals("Ray Of Sun.opus", SharedMusicFolder.fileNameOf(relativePath))
    }

    @Test
    fun aSongWithoutAnAlbumSitsUnderItsArtist() {
        assertEquals("Music/Drift/Band/", SharedMusicFolder.folderOf("Band/Single.m4a"))
        assertEquals("Single.m4a", SharedMusicFolder.fileNameOf("Band/Single.m4a"))
    }

    @Test
    fun aFileWithoutFoldersSitsInTheDriftFolder() {
        assertEquals("Music/Drift/", SharedMusicFolder.folderOf("Song.opus"))
        assertEquals("Song.opus", SharedMusicFolder.fileNameOf("Song.opus"))
    }

    @Test
    fun mediaStoreGetsTheMimeTypeWithoutCodecParameters() {
        assertEquals("audio/ogg", SharedMusicFolder.baseMimeType("""audio/ogg; codecs="opus""""))
        assertEquals("audio/mp4", SharedMusicFolder.baseMimeType("audio/mp4"))
    }

    @Test
    fun decodesTheCoreStatus() {
        val json = """{"place":"public","publicAvailable":true,"moving":true,"remaining":4,"error":""}"""

        val status = DriftJson.decodeFromString<DownloadLocationStatus>(json)

        assertEquals(DownloadPlace.Public, status.place)
        assertTrue(status.publicAvailable && status.moving)
        assertEquals(4, status.remaining)
    }

    @Test
    fun theDefaultIsPrivate() {
        val status = DriftJson.decodeFromString<DownloadLocationStatus>("{}")

        assertEquals(DownloadPlace.Private, status.place)
    }

    @Test
    fun theProgressLineNamesTheDestination() {
        val toMusic = DownloadLocationStatus(place = DownloadPlace.Public, moving = true, remaining = 3)
        val back = DownloadLocationStatus(place = DownloadPlace.Private, moving = true, remaining = 1)

        assertEquals("Moving 3 songs to the Music folder…", moveProgressText(toMusic))
        assertEquals("Moving 1 song back into Drift…", moveProgressText(back))
    }

    @Test
    fun aFinishedMoveSaysNothing() {
        assertNull(moveProgressText(DownloadLocationStatus(place = DownloadPlace.Public)))
    }

    @Test
    fun aMoveThatStoppedOnAnErrorSaysSongsStillPlay() {
        val stuck = DownloadLocationStatus(place = DownloadPlace.Public, remaining = 2, error = "boom")

        assertEquals("2 songs could not be moved yet and still play from where they are.", moveProgressText(stuck))
    }

    @Test
    fun theSettingSaysDriftManagesTheFolder() {
        assertTrue(MUSIC_FOLDER_DESCRIPTION.contains("Drift manages this folder"))
        assertTrue(MUSIC_FOLDER_DESCRIPTION.contains("deletes them when you remove a download"))
    }
}
