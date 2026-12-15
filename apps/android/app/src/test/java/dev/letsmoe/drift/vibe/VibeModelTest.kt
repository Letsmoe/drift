package dev.letsmoe.drift.vibe

import dev.letsmoe.drift.core.DriftJson
import dev.letsmoe.drift.core.model.Item
import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.Shelf
import dev.letsmoe.drift.core.model.VibeMix
import dev.letsmoe.drift.ui.player.contextLabel
import kotlinx.serialization.decodeFromString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VibeModelTest {
    @Test
    fun rainIsBlueGreyAndSunIsWarm() {
        val rain = vibeColors(listOf("rain"), "rain")
        val sun = vibeColors(listOf("sun"), "sunny")

        assertTrue("rain has more blue than red", blue(rain.top) > red(rain.top))
        assertTrue("sun has more red than blue", red(sun.top) > blue(sun.top))
    }

    @Test
    fun twoThemesGiveTheTopOfEachAndOneGivesItsOwnPair() {
        val rainOverCalm = vibeColors(listOf("rain", "calm"), "rainy sunday")

        assertEquals(vibeColors(listOf("rain"), "").top, rainOverCalm.top)
        assertEquals(vibeColors(listOf("calm"), "").top, rainOverCalm.bottom)
        assertNotEquals(vibeColors(listOf("rain"), "").top, vibeColors(listOf("rain"), "").bottom)
    }

    @Test
    fun aPhraseWithoutThemeGetsItsOwnOpaqueColoursFromItsWords() {
        val first = vibeColors(emptyList(), "paris cafe")
        val again = vibeColors(emptyList(), "  Paris Cafe ")
        val other = vibeColors(emptyList(), "berlin")

        assertEquals(first, again)
        assertNotEquals(first, other)
        assertEquals(0xFF000000, first.top and 0xFF000000)
        assertEquals(0xFF000000, first.bottom and 0xFF000000)
    }

    @Test
    fun anUnknownThemeFallsBackToThePhraseColours() {
        assertEquals(vibeColors(emptyList(), "x"), vibeColors(listOf("not-a-theme"), "x"))
    }

    @Test
    fun hsvConvertsThePrimariesAndGrey() {
        assertEquals(0xFFFF0000, hsvToArgb(0f, 1f, 1f))
        assertEquals(0xFF00FF00, hsvToArgb(120f, 1f, 1f))
        assertEquals(0xFF0000FF, hsvToArgb(240f, 1f, 1f))
        assertEquals(0xFF7F7F7F, hsvToArgb(0f, 0f, 0.5f))
    }

    @Test
    fun aMixIsOfferedOnlyWhenTheCoreKnowsAWordAndTheTextIsShort() {
        assertTrue(offersVibeMix("rainy sunday", knownWordCount = 2))
        assertFalse(offersVibeMix("some artist name", knownWordCount = 0))
        assertFalse(offersVibeMix("   ", knownWordCount = 2))
        assertFalse(offersVibeMix("one two three four five six seven eight nine", knownWordCount = 1))
    }

    @Test
    fun aNameTypedInFullIsAClearMatchAndNeedsNoMix() {
        val shelves = listOf(
            Shelf(title = "Artists", items = listOf(Item(kind = ItemKind.Artist, title = "Rain"))),
            Shelf(title = "Songs", items = listOf(Item(kind = ItemKind.Song, title = "Sunday Rain (Live)"))),
        )

        assertTrue(isClearSearchMatch("rain", shelves))
        assertTrue(isClearSearchMatch("  RAIN ", shelves))
        assertFalse(isClearSearchMatch("sunday rain", shelves))
        assertFalse(isClearSearchMatch("rainy sunday", shelves))
        assertFalse(isClearSearchMatch("", shelves))
    }

    @Test
    fun podcastsAreNotNamesThatBlockAMix() {
        val shelves = listOf(Shelf(title = "Podcasts", items = listOf(Item(kind = ItemKind.Podcast, title = "Focus"))))

        assertFalse(isClearSearchMatch("focus", shelves))
    }

    @Test
    fun theQueueContextMatchesWhatTheCoreWrites() {
        assertEquals("vibe:rainy sunday", vibeContext("  Rainy   Sunday "))
        assertEquals("Vibe mix · Rainy Sunday", vibeContextLabel("vibe:rainy sunday"))
        assertEquals("Vibe mix · Late Night Drive", contextLabel("vibe:late night drive"))
        assertNull(vibeContextLabel("era:1980:artist:x"))
        assertNull(vibeContextLabel("vibe:"))
    }

    @Test
    fun theNameBeforeTheCoreAnswersCapitalisesEveryWord() {
        assertEquals("Late Night Drive", vibeTitle("late  night drive"))
        assertEquals("80s", vibeTitle(" 80s "))
    }

    @Test
    fun songsAppearOneAfterAnotherWithABoundedWait() {
        assertEquals(0L, trackEnterDelayMillis(0))
        assertTrue(trackEnterDelayMillis(3) > trackEnterDelayMillis(2))
        assertEquals(trackEnterDelayMillis(100), trackEnterDelayMillis(200))
    }

    @Test
    fun everyExampleIsAShortPhraseAndTheyAreDistinct() {
        assertEquals(VibeExamples.size, VibeExamples.toSet().size)
        assertTrue(VibeExamples.all { example -> example.split(" ").size <= 3 && example == example.lowercase() })
    }

    @Test
    fun aMixFromTheCoreIsReadWithItsVibe() {
        val encoded = """{"vibe":{"phrase":"rainy sunday","name":"Rainy Sunday","themes":["rain","calm"],""" +
            """"steering":{"novelty":0,"energy":-0.8},"decade":0,"queries":["rainy sunday"],"known":["rainy","sunday"],""" +
            """"terms":[],"cues":["rain"]},"tracks":[{"videoId":"a","title":"Drizzle"}]}"""

        val mix = DriftJson.decodeFromString<VibeMix>(encoded)

        assertEquals("Rainy Sunday", mix.vibe.name)
        assertEquals(listOf("rain", "calm"), mix.vibe.themes)
        assertEquals(2, mix.vibe.known.size)
        assertEquals(-0.8, mix.vibe.steering.energy, 0.0001)
        assertEquals("a", mix.tracks.single().videoId)
    }

    private fun red(color: Long): Long = (color shr 16) and 0xFF

    private fun blue(color: Long): Long = color and 0xFF
}
