package dev.letsmoe.drift.ui.player

import dev.letsmoe.drift.core.model.QueueEntry
import dev.letsmoe.drift.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueGesturesTest {
    private fun entry(id: Long, autoplay: Boolean = false) =
        QueueEntry(id = id, track = Track(videoId = "video$id"), autoplay = autoplay)

    private fun ids(entries: List<QueueEntry>) = entries.map { entry -> entry.id }

    @Test
    fun playedAndCurrentEntriesAcceptNoGesture() {
        assertTrue(gesturesFor(queuePosition = 0, currentIndex = 2).isEmpty())
        assertTrue(gesturesFor(queuePosition = 2, currentIndex = 2).isEmpty())
    }

    @Test
    fun nothingAcceptsGesturesWithoutACurrentEntry() {
        assertTrue(gesturesFor(queuePosition = 0, currentIndex = -1).isEmpty())
    }

    @Test
    fun aReadOnlyQueueAcceptsNoGesture() {
        assertTrue(gesturesFor(queuePosition = 3, currentIndex = 2, isReadOnly = true).isEmpty())
        assertTrue(gesturesFor(queuePosition = 5, currentIndex = 2, isReadOnly = true).isEmpty())
    }

    @Test
    fun theEntryRightAfterTheCurrentOneCannotBePlayedNext() {
        val gestures = gesturesFor(queuePosition = 3, currentIndex = 2)

        assertEquals(setOf(QueueGesture.Remove, QueueGesture.Reorder), gestures)
    }

    @Test
    fun laterUpcomingEntriesAcceptEveryGesture() {
        val gestures = gesturesFor(queuePosition = 5, currentIndex = 2)

        assertEquals(setOf(QueueGesture.Remove, QueueGesture.PlayNext, QueueGesture.Reorder), gestures)
    }

    @Test
    fun draggingOverAnotherRowTakesItsPlace() {
        val upcoming = listOf(entry(1), entry(2), entry(3), entry(4))

        assertEquals(listOf(3L, 1L, 2L, 4L), ids(moveEntry(upcoming, draggedId = 3, targetId = 1)))
        assertEquals(listOf(2L, 3L, 4L, 1L), ids(moveEntry(upcoming, draggedId = 1, targetId = 4)))
    }

    @Test
    fun draggingOverAHeaderOrOntoItselfChangesNothing() {
        val upcoming = listOf(entry(1), entry(2))

        assertSame(upcoming, moveEntry(upcoming, draggedId = 1, targetId = 99))
        assertSame(upcoming, moveEntry(upcoming, draggedId = 99, targetId = 1))
        assertSame(upcoming, moveEntry(upcoming, draggedId = 2, targetId = 2))
    }

    @Test
    fun aMovedAutoplayEntryBecomesTheUsers() {
        val upcoming = listOf(entry(1), entry(2, autoplay = true))

        val moved = moveEntry(upcoming, draggedId = 2, targetId = 1)

        assertFalse(moved.first().autoplay)
    }

    @Test
    fun playNextPutsTheEntryFirst() {
        val upcoming = listOf(entry(1), entry(2), entry(3))

        assertEquals(listOf(3L, 1L, 2L), ids(moveToFront(upcoming, 3)))
        assertTrue(moveToFront(emptyList(), 3).isEmpty())
    }

    @Test
    fun theDropIndexCountsFromAfterTheCurrentEntry() {
        val upcoming = listOf(entry(1), entry(2), entry(3))

        assertEquals(5, queueIndexAfterDrop(upcoming, entryId = 3, currentIndex = 2))
        assertEquals(1, queueIndexAfterDrop(upcoming, entryId = 1, currentIndex = 0))
        assertNull(queueIndexAfterDrop(upcoming, entryId = 99, currentIndex = 0))
    }

    @Test
    fun aRemovedEntryComesBackWhereItWas() {
        val upcoming = listOf(entry(1), entry(2), entry(3))
        val removed = upcoming[1]

        val withoutIt = withoutEntry(upcoming, removed.id)
        assertEquals(listOf(1L, 3L), ids(withoutIt))
        assertEquals(listOf(1L, 2L, 3L), ids(withEntryAt(withoutIt, removed, 1)))
        assertEquals(listOf(1L, 3L, 2L), ids(withEntryAt(withoutIt, removed, 50)))
    }

    @Test
    fun onlyTheFirstAutoplayEntryStartsTheSection() {
        val upcoming = listOf(entry(1), entry(2, autoplay = true), entry(3, autoplay = true))

        assertFalse(startsAutoplaySection(upcoming, 0))
        assertTrue(startsAutoplaySection(upcoming, 1))
        assertFalse(startsAutoplaySection(upcoming, 2))
        assertTrue(startsAutoplaySection(listOf(entry(1, autoplay = true)), 0))
    }
}
