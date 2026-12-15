package dev.letsmoe.drift.era

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EraPaletteTest {
    @Test
    fun everyDecadeOfTheGenrePickerHasItsOwnLook() {
        val looks = genreDecades(currentYear = 2026).map { decade -> eraPalette(decade).look }

        assertEquals(looks.size, looks.toSet().size)
    }

    @Test
    fun anyYearOfADecadeGivesThatDecadesPalette() {
        assertEquals(eraPalette(1980), eraPalette(1987))
        assertEquals(EraLook.Synthwave, eraPalette(1980).look)
        assertEquals(EraLook.Chrome, eraPalette(2000).look)
    }

    @Test
    fun decadesOutsideTheKnownRangeBorrowTheNearestLook() {
        assertEquals(EraLook.Diner, eraPalette(1930).look)
        assertEquals(EraLook.Modern, eraPalette(2030).look)
    }

    @Test
    fun blendingMovesFromOneColourToTheOther() {
        assertEquals(0xFF000000, blendColors(0xFF000000, 0xFFFFFFFF, 0f))
        assertEquals(0xFFFFFFFF, blendColors(0xFF000000, 0xFFFFFFFF, 1f))
        assertEquals(0xFF7F7F7F, blendColors(0xFF000000, 0xFFFFFFFF, 0.5f))
        assertEquals(0xFFFFFFFF, blendColors(0xFF000000, 0xFFFFFFFF, 3f))
    }

    @Test
    fun inkIsDarkOnLightColoursAndWhiteOnDarkOnes() {
        assertEquals(ERA_DARK_INK, readableInk(0xFFFFC8B8))
        assertEquals(ERA_LIGHT_INK, readableInk(0xFF0A0B1E))
        assertEquals(ERA_LIGHT_INK, readableInk(eraPalette(1980).bottom))
    }

    @Test
    fun hsvColoursHitThePrimaries() {
        assertEquals(0xFFFF0000, hsvColor(0f, 1f, 1f))
        assertEquals(0xFF00FF00, hsvColor(120f, 1f, 1f))
        assertEquals(0xFF0000FF, hsvColor(240f, 1f, 1f))
        assertEquals(0xFFFFFFFF, hsvColor(77f, 0f, 1f))
        assertEquals(hsvColor(10f, 1f, 1f), hsvColor(370f, 1f, 1f))
    }

    @Test
    fun everyGenreHasItsOwnHueAndTilesLeanTowardTheDecade() {
        val hues = EraGenres.map { genre -> genreHue(genre) }
        assertEquals(EraGenres.size, hues.toSet().size)

        val eighties = genreTileColors("Rock", eraPalette(1980))
        val twenties = genreTileColors("Rock", eraPalette(2020))
        assertNotEquals(eighties, twenties)
        assertEquals(genreTileColors("Rock", eraPalette(1980)), eighties)
    }

    @Test
    fun theButtonNamesTheRadioItStarts() {
        assertEquals("Play 80s Rock", eraPlayLabel("Rock", 1980))
        assertEquals("Play 2000s Hip hop", eraPlayLabel("Hip hop", 2000))
        assertEquals("Playing 70s Funk", eraPlayingLabel("Funk", 1970))
    }

    @Test
    fun theCardNearestTheMiddleIsTheChosenOne() {
        assertEquals(2, nearestItemIndex(listOf(-300, -100, 10, 250), targetCenter = 0))
        assertEquals(0, nearestItemIndex(listOf(-50, 50), targetCenter = 0))
        assertNull(nearestItemIndex(emptyList(), targetCenter = 0))
    }

    @Test
    fun aCardFadesOutOfChosenOverOneStride() {
        assertEquals(1f, centerFraction(itemCenter = 500, targetCenter = 500, stride = 200), 0.001f)
        assertEquals(0.5f, centerFraction(itemCenter = 600, targetCenter = 500, stride = 200), 0.001f)
        assertEquals(0f, centerFraction(itemCenter = 900, targetCenter = 500, stride = 200), 0.001f)
        assertEquals(0f, centerFraction(itemCenter = 500, targetCenter = 500, stride = 0), 0.001f)
        assertTrue(centerFraction(itemCenter = 450, targetCenter = 500, stride = 200) > 0.7f)
    }
}
