package dev.letsmoe.drift.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackAccentTest {
    @Test
    fun everyHueStaysReadableOnTheDarkSurfaces() {
        for (hue in 0 until 360 step 5) {
            val accent = softAccentOf(hue.toFloat(), saturation = 1f)

            assertTrue("hue $hue on canvas", contrastRatio(accent, Canvas) >= 4.5f)
            assertTrue("hue $hue on raised surface", contrastRatio(accent, SurfaceRaised) >= 4.5f)
        }
    }

    @Test
    fun aGreyCoverGetsTheCalmFallback() {
        assertEquals(SoftAccent, softAccentOf(hue = 120f, saturation = 0.05f))
    }

    @Test
    fun theFallbackItselfIsReadable() {
        assertTrue(contrastRatio(SoftAccent, Canvas) >= 4.5f)
    }

    @Test
    fun primaryButtonsHaveStrongContrast() {
        assertTrue(contrastRatio(Ink, OnInk) >= 12f)
    }

    @Test
    fun contrastRatioMatchesTheKnownExtremes() {
        val ratio = contrastRatio(androidx.compose.ui.graphics.Color.White, androidx.compose.ui.graphics.Color.Black)

        assertEquals(21f, ratio, 0.01f)
    }
}
