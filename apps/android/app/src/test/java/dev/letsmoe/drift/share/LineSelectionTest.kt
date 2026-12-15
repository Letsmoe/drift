package dev.letsmoe.drift.share

import dev.letsmoe.drift.core.model.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LineSelectionTest {
    // Indices 0..2 are a stanza, 3 is the blank line between stanzas, 4..8 are the next stanza.
    private val lines = listOf("a", "b", "c", "", "d", "e", "f", "g", "h").map { text -> LyricLine(text = text) }

    @Test
    fun tappingALineSelectsIt() {
        assertEquals(LineSelection(1, 1), toggleLine(lines, null, 1))
    }

    @Test
    fun tappingABlankLineChangesNothing() {
        assertNull(toggleLine(lines, null, 3))
        assertEquals(LineSelection(1, 1), toggleLine(lines, LineSelection(1, 1), 3))
    }

    @Test
    fun tappingTheOnlySelectedLineClearsIt() {
        assertNull(toggleLine(lines, LineSelection(1, 1), 1))
    }

    @Test
    fun tappingTheNextLineExtendsDownwards() {
        assertEquals(LineSelection(1, 2), toggleLine(lines, LineSelection(1, 1), 2))
    }

    @Test
    fun tappingThePreviousLineExtendsUpwards() {
        assertEquals(LineSelection(0, 1), toggleLine(lines, LineSelection(1, 1), 0))
    }

    @Test
    fun extendingStepsOverTheBlankLineBetweenStanzas() {
        assertEquals(LineSelection(2, 4), toggleLine(lines, LineSelection(2, 2), 4))
        assertEquals(LineSelection(2, 4), toggleLine(lines, LineSelection(4, 4), 2))
    }

    @Test
    fun theLastLineOfALongerRunIsTakenOffAgain() {
        assertEquals(LineSelection(0, 1), toggleLine(lines, LineSelection(0, 2), 2))
    }

    @Test
    fun theFirstLineOfALongerRunIsTakenOffAgain() {
        assertEquals(LineSelection(1, 2), toggleLine(lines, LineSelection(0, 2), 0))
    }

    @Test
    fun takingOffTheEndStepsOverABlankLine() {
        assertEquals(LineSelection(0, 2), toggleLine(lines, LineSelection(0, 4), 4))
    }

    @Test
    fun aRunStopsAtFourLines() {
        val full = LineSelection(4, 7)

        assertEquals(MAX_SHARE_LINES, sungLineCount(lines, full))
        assertEquals(LineSelection(8, 8), toggleLine(lines, full, 8))
    }

    @Test
    fun aDistantLineStartsANewRun() {
        assertEquals(LineSelection(7, 7), toggleLine(lines, LineSelection(0, 1), 7))
    }

    @Test
    fun aLineInTheMiddleOfARunStartsANewRun() {
        assertEquals(LineSelection(1, 1), toggleLine(lines, LineSelection(0, 2), 1))
    }

    @Test
    fun selectedTextsSkipBlankLines() {
        assertEquals(listOf("c", "d"), selectedTexts(lines, LineSelection(2, 4)))
    }

    @Test
    fun blankLinesDoNotCountTowardsTheLimit() {
        assertEquals(2, sungLineCount(lines, LineSelection(2, 4)))
    }

    @Test
    fun noSelectionOutsideTheLyrics() {
        assertNull(selectionOf(lines, -1))
        assertNull(selectionOf(lines, lines.size))
    }
}
