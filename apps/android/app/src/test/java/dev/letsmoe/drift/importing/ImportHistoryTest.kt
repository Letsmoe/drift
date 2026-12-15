package dev.letsmoe.drift.importing

import dev.letsmoe.drift.core.model.ImportSourceKind
import dev.letsmoe.drift.core.model.ImportSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportHistoryTest {
    private val lastFmSummary = ImportSummary(plays = 52_000, playTracks = 4_200)

    @Test
    fun aHistoryAloneCanBeImported() {
        val state = ImportState(summary = lastFmSummary, includePlays = true)

        assertEquals(1, state.selectedItemCount)
        assertTrue(state.canStart)
        assertFalse(ImportState(summary = lastFmSummary, includePlays = false).canStart)
    }

    @Test
    fun aHistoryTheSourceDoesNotHoldCountsForNothing() {
        assertFalse(ImportState(summary = ImportSummary(liked = 3), includePlays = true).canStart)
    }

    @Test
    fun theLimitsOnOfferAreTheOnesThatCutSomething() {
        val state = ImportState(summary = lastFmSummary)

        assertEquals(listOf(250, 1_000, 0), state.playLimitChoices)
        assertEquals(listOf(0), ImportState(summary = ImportSummary(plays = 90, playTracks = 40)).playLimitChoices)
        assertEquals(emptyList<Int>(), ImportState().playLimitChoices)
    }

    @Test
    fun aShortHistoryStartsWithAllSongsAndALongOneWithTheDefaultLimit() {
        assertEquals(0, ImportState.initialPlayLimit(300))
        assertEquals(0, ImportState.initialPlayLimit(1_000))
        assertEquals(1_000, ImportState.initialPlayLimit(4_200))
    }

    @Test
    fun theSongsToMatchFollowTheLimit() {
        val limited = ImportState(summary = lastFmSummary, includePlays = true, playTrackLimit = 1_000)
        val all = limited.copy(playTrackLimit = 0)
        val roomy = limited.copy(playTrackLimit = 5_000)

        assertEquals(1_000, limited.playSongsToMatch)
        assertEquals(4_200, all.playSongsToMatch)
        assertEquals(4_200, roomy.playSongsToMatch)
    }

    @Test
    fun theOptionsCarryTheHistoryChoice() {
        val options = ImportState(summary = lastFmSummary, includePlays = true, playTrackLimit = 250).toOptions()

        assertTrue(options.plays)
        assertEquals(250, options.playTrackLimit)
        assertFalse(options.liked)
    }

    @Test
    fun theMatchingTimeIsRoughAndRoundedDown() {
        assertEquals(0, ImportState.estimatedMatchMinutes(100))
        assertEquals(3, ImportState.estimatedMatchMinutes(1_000))
        assertEquals(16, ImportState.estimatedMatchMinutes(5_000))
    }

    @Test
    fun everyServiceReadsItsOwnFileKind() {
        assertEquals(ImportSourceKind.Export, ImportService.Spotify.fileKind)
        assertEquals(ImportSourceKind.AppleMusic, ImportService.AppleMusic.fileKind)
        assertEquals(ImportSourceKind.Deezer, ImportService.Deezer.fileKind)
        assertEquals(ImportSourceKind.LastFm, ImportService.LastFm.fileKind)
    }

    @Test
    fun onlyTheServicesWithPublicPagesTakeALink() {
        assertEquals(ImportSourceKind.Url, ImportService.Spotify.linkKind)
        assertEquals(ImportSourceKind.DeezerUrl, ImportService.Deezer.linkKind)
        assertNull(ImportService.AppleMusic.linkKind)
        assertNull(ImportService.LastFm.linkKind)
    }

    @Test
    fun aSourceKindFindsItsService() {
        assertEquals(ImportService.Deezer, ImportService.of(ImportSourceKind.DeezerUrl))
        assertEquals(ImportService.Spotify, ImportService.of(ImportSourceKind.Url))
        assertEquals(ImportService.LastFm, ImportService.of(ImportSourceKind.LastFm))
    }

    @Test
    fun everyServiceExplainsHowToGetItsExport() {
        ImportService.entries.forEach { service ->
            assertTrue(service.label, service.steps.isNotEmpty())
            assertTrue(service.label, service.links.isNotEmpty())
            service.links.forEach { link -> assertTrue(link.url, link.url.startsWith("https://")) }
            assertNotNull(service.fileButton)
        }
    }
}
