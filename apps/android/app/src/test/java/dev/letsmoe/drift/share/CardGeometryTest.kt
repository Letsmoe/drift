package dev.letsmoe.drift.share

import org.junit.Assert.assertEquals
import org.junit.Test

class CardGeometryTest {
    @Test
    fun aWideImageLosesItsSidesForASquare() {
        assertEquals(CropRegion(280, 0, 720, 720), centerCrop(1280, 720, 1f))
    }

    @Test
    fun aSquareImageLosesItsTopAndBottomForAStory() {
        val region = centerCrop(1000, 1000, 9f / 16f)

        assertEquals(562, region.width)
        assertEquals(1000, region.height)
        assertEquals(219, region.left)
        assertEquals(0, region.top)
    }

    @Test
    fun aTallImageLosesItsTopAndBottomForASquare() {
        assertEquals(CropRegion(0, 100, 400, 400), centerCrop(400, 600, 1f))
    }

    @Test
    fun anImageOfTheTargetShapeIsKeptWhole() {
        assertEquals(CropRegion(0, 0, 500, 500), centerCrop(500, 500, 1f))
    }

    @Test
    fun boxesAreMatchedToTheClosestFormat() {
        assertEquals(CardFormat.Story, formatForBox(9f, 16f))
        assertEquals(CardFormat.Square, formatForBox(1f, 1f))
        assertEquals(CardFormat.Story, formatForBox(0.6f, 1f))
        assertEquals(CardFormat.Square, formatForBox(0.9f, 1f))
    }

    @Test
    fun linesRevealOneAfterTheOther() {
        assertEquals(0f, lineReveal(0, 3, 0f), 0.001f)
        assertEquals(1f, lineReveal(0, 3, 1f), 0.001f)
        assertEquals(1f, lineReveal(2, 3, 1f), 0.001f)
        assertEquals(true, lineReveal(0, 3, 0.4f) > lineReveal(1, 3, 0.4f))
    }

    @Test
    fun aLaterLineWaitsForTheEarlierOnes() {
        assertEquals(0f, lineReveal(3, 4, 0.2f), 0.001f)
    }

    @Test
    fun noLinesMeansNothingToReveal() {
        assertEquals(0f, lineReveal(0, 0, 1f), 0.001f)
    }
}
