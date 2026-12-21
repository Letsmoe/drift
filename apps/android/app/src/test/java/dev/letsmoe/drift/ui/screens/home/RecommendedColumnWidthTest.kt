package dev.letsmoe.drift.ui.screens.home

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class RecommendedColumnWidthTest {
    private fun assertWidth(expected: Dp, actual: Dp) {
        assertEquals(expected.value, actual.value, 0.01f)
    }

    @Test
    fun aPhoneShowsOneColumnAndAPeekOfTheNext() {
        assertWidth(337.dp, recommendedColumnWidth(393.dp))
    }

    @Test
    fun aPortraitTabletShowsTwoColumns() {
        // A Redmi Pad in portrait: 686 dp, minus the edge padding and the peek, in two.
        assertWidth(315.dp, recommendedColumnWidth(686.dp))
    }
}
