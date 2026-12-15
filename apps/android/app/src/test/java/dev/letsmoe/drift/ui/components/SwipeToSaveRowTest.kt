package dev.letsmoe.drift.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeToSaveRowTest {
    @Test
    fun theRowOnlyFollowsASwipeToTheRight() {
        assertEquals(0f, swipeToSaveOffset(requested = -40f, widthPx = 1000f), 0f)
        assertEquals(120f, swipeToSaveOffset(requested = 120f, widthPx = 1000f), 0f)
    }

    @Test
    fun theRowStopsAtHalfItsWidth() {
        assertEquals(500f, swipeToSaveOffset(requested = 900f, widthPx = 1000f), 0f)
    }

    @Test
    fun releasingBeforeTheCommitDistanceSavesNothing() {
        assertFalse(swipeToSaveCommits(offset = 299f, widthPx = 1000f))
    }

    @Test
    fun releasingPastTheCommitDistanceSaves() {
        assertTrue(swipeToSaveCommits(offset = 300f, widthPx = 1000f))
    }

    @Test
    fun aRowThatWasNotMeasuredYetNeverCommits() {
        assertFalse(swipeToSaveCommits(offset = 50f, widthPx = 0f))
    }
}
