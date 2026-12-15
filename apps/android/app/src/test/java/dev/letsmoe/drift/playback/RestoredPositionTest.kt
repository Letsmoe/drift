package dev.letsmoe.drift.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RestoredPositionTest {
    @Test
    fun theRestoredEntryStartsWhereItWasLeft() {
        val position = RestoredPosition()
        position.remember(restoredEntryId = 7, seconds = 42)

        assertEquals(42_000L, position.take(7))
    }

    @Test
    fun otherEntriesStartAtTheBeginning() {
        val position = RestoredPosition()
        position.remember(restoredEntryId = 7, seconds = 42)

        assertEquals(0L, position.take(8))
        assertEquals(42_000L, position.take(7))
    }

    @Test
    fun theRestoredPositionIsUsedOnlyOnce() {
        val position = RestoredPosition()
        position.remember(restoredEntryId = 7, seconds = 42)
        position.take(7)

        assertEquals(0L, position.take(7))
    }

    @Test
    fun nothingRestoredStartsAtTheBeginning() {
        assertEquals(0L, RestoredPosition().take(1))
    }

    @Test
    fun aNegativePositionIsTakenForTheBeginning() {
        val position = RestoredPosition()
        position.remember(restoredEntryId = 7, seconds = -5)

        assertEquals(0L, position.take(7))
    }

    @Test
    fun thePlayersEntryAndWholeSecondsAreSaved() {
        assertEquals(PositionToSave(entryId = 3, seconds = 12), positionToSave(3, 12_900))
    }

    @Test
    fun nothingIsSavedWhileThePlayerHoldsNoEntry() {
        assertNull(positionToSave(null, 12_900))
    }

    @Test
    fun anUnknownPositionIsSavedAsTheStart() {
        assertEquals(0, positionToSave(3, -1)?.seconds)
    }
}
