package dev.letsmoe.drift.ui.screens.importing

import androidx.compose.ui.graphics.Color
import dev.letsmoe.drift.core.model.ImportCategoryCount
import dev.letsmoe.drift.core.model.ImportPlaylistResult
import dev.letsmoe.drift.core.model.ImportResult
import dev.letsmoe.drift.core.model.ImportSourceKind
import dev.letsmoe.drift.importing.ImportService
import dev.letsmoe.drift.importing.ImportState
import dev.letsmoe.drift.ui.theme.Canvas
import dev.letsmoe.drift.ui.theme.contrastRatio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportPresentationTest {
    @Test
    fun whiteTextIsReadableOnEveryDeepBrandColour() {
        ImportProvider.entries.forEach { provider ->
            val brand = brandOf(provider)

            assertTrue("$provider text", contrastRatio(Color.White, brand.deep) >= 4.5f)
        }
    }

    @Test
    fun aWhiteGlyphIsVisibleOnTheTopOfEveryTile() {
        ImportProvider.entries.forEach { provider ->
            assertTrue("$provider glyph", contrastRatio(Color.White, brandOf(provider).tileTop) >= 3f)
        }
    }

    @Test
    fun theBrightColourStandsOutOnThePage() {
        ImportProvider.entries.forEach { provider ->
            assertTrue("$provider ring", contrastRatio(brandOf(provider).bright, Canvas) >= 3f)
        }
    }

    @Test
    fun everyProviderHasItsOwnColour() {
        val colours = ImportProvider.entries.map { provider -> brandOf(provider).deep }.toSet()

        assertEquals(ImportProvider.entries.size, colours.size)
    }

    @Test
    fun anAccountImportReadsYouTubeMusicAndTheRestFollowTheirService() {
        assertEquals(
            ImportProvider.YouTubeMusic,
            providerOf(ImportState(sourceKind = ImportSourceKind.YouTubeAccount)),
        )
        assertEquals(ImportProvider.Deezer, providerOf(ImportState(sourceKind = ImportSourceKind.DeezerUrl)))
        assertEquals(ImportProvider.LastFm, providerOf(ImportService.LastFm))
        assertNotEquals(providerOf(ImportService.Spotify), providerOf(ImportService.AppleMusic))
    }

    @Test
    fun theRecentFeedKeepsTheNewestFirstAndAFewOfThem() {
        var recent = emptyList<String>()
        listOf("One", "Two", "Three", "Four").forEach { name -> recent = recentItems(recent, name) }

        assertEquals(listOf("Four", "Three", "Two"), recent)
    }

    @Test
    fun theRecentFeedIgnoresBlanksAndRepeats() {
        val recent = recentItems(emptyList(), "  Song  ")

        assertEquals(listOf("Song"), recent)
        assertEquals(recent, recentItems(recent, "Song"))
        assertEquals(recent, recentItems(recent, "   "))
    }

    @Test
    fun theTotalCountsEverythingThatWasBroughtOver() {
        val result = ImportResult(
            liked = ImportCategoryCount(matched = 10, unmatched = 2),
            albums = ImportCategoryCount(matched = 3),
            artists = ImportCategoryCount(matched = 4),
            shows = ImportCategoryCount(matched = 1),
            plays = ImportCategoryCount(matched = 20),
            playlists = listOf(ImportPlaylistResult(matched = 7), ImportPlaylistResult(matched = 5)),
        )

        assertEquals(50, totalBroughtOver(result))
    }

    @Test
    fun thePercentNeverReadsHundredBeforeTheEnd() {
        assertEquals("0%", percentLabel(0f, isFinished = false))
        assertEquals("42%", percentLabel(0.42f, isFinished = false))
        assertEquals("99%", percentLabel(1f, isFinished = false))
        assertEquals("100%", percentLabel(1f, isFinished = true))
    }
}
