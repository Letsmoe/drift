package dev.letsmoe.drift.ui.screens.artist

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistHeroHeightTest {
    private fun assertHeight(expected: Dp, actual: Dp) {
        assertEquals(expected.value, actual.value, 0.01f)
    }

    @Test
    fun aPhoneKeepsTheSquareImage() {
        assertHeight(360.dp, artistHeroHeight(pageWidth = 393.dp, pageHeight = 850.dp))
    }

    @Test
    fun aLandscapePaneGetsABannerOfPartOfItsHeight() {
        // The pane beside the player on a Redmi Pad in landscape.
        assertHeight(279.dp, artistHeroHeight(pageWidth = 758.dp, pageHeight = 620.dp))
    }

    @Test
    fun aShortPaneKeepsAReadableBanner() {
        assertHeight(240.dp, artistHeroHeight(pageWidth = 900.dp, pageHeight = 400.dp))
    }

    @Test
    fun aTallWidePageIsNeverTallerThanOnAPhone() {
        // A tablet in portrait.
        assertHeight(360.dp, artistHeroHeight(pageWidth = 686.dp, pageHeight = 1093.dp))
    }
}
