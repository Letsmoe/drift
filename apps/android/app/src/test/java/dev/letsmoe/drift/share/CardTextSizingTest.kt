package dev.letsmoe.drift.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CardTextSizingTest {
    @Test
    fun aShortLineIsSetBig() {
        assertEquals(104, lyricFontSize(listOf("Hold on"), CardFormat.Story))
    }

    @Test
    fun theBucketEdgesBelongToTheBiggerSize() {
        assertEquals(104, lyricFontSize(listOf("x".repeat(30)), CardFormat.Story))
        assertEquals(88, lyricFontSize(listOf("x".repeat(31)), CardFormat.Story))
        assertEquals(88, lyricFontSize(listOf("x".repeat(60)), CardFormat.Story))
        assertEquals(74, lyricFontSize(listOf("x".repeat(100)), CardFormat.Story))
        assertEquals(62, lyricFontSize(listOf("x".repeat(150)), CardFormat.Story))
        assertEquals(52, lyricFontSize(listOf("x".repeat(151)), CardFormat.Story))
    }

    @Test
    fun theCharactersOfAllLinesCount() {
        val fourLines = List(4) { "x".repeat(20) }

        assertEquals(74, lyricFontSize(fourLines, CardFormat.Story))
    }

    @Test
    fun squaresSetTheTypeSmaller() {
        assertEquals(83, lyricFontSize(listOf("Hold on"), CardFormat.Square))
    }

    @Test
    fun typeNeverGetsTooSmall() {
        assertTrue(lyricFontSize(listOf("x".repeat(500)), CardFormat.Square) >= 40)
        assertEquals(40, smallerFontSize(41))
        assertEquals(40, smallerFontSize(40))
    }

    @Test
    fun smallerFontSizeStepsDownTenPercent() {
        assertEquals(90, smallerFontSize(100))
    }

    @Test
    fun formatsKeepTheirPixelSizes() {
        assertEquals(1920, CardFormat.Story.height)
        assertEquals(1080, CardFormat.Square.height)
        assertEquals(CardFormat.Story.width, CardFormat.Square.width)
    }
}
