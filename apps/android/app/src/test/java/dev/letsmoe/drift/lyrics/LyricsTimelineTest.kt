package dev.letsmoe.drift.lyrics

import dev.letsmoe.drift.core.model.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsTimelineTest {
    private val lines = listOf(
        LyricLine("first", 1_000),
        LyricLine("second", 5_000),
        LyricLine("", 9_000),
        LyricLine("third", 12_000),
    )

    @Test
    fun isBeforeTheFirstLineUntilItStarts() {
        assertEquals(-1, activeLineIndex(lines, 0))
        assertEquals(-1, activeLineIndex(lines, 999))
    }

    @Test
    fun aLineIsActiveFromItsStartTime() {
        assertEquals(0, activeLineIndex(lines, 1_000))
        assertEquals(0, activeLineIndex(lines, 4_999))
        assertEquals(1, activeLineIndex(lines, 5_000))
    }

    @Test
    fun blankLinesCountSoGapsHaveNoActiveText() {
        assertEquals(2, activeLineIndex(lines, 10_000))
    }

    @Test
    fun staysOnTheLastLineAfterItStarts() {
        assertEquals(3, activeLineIndex(lines, 12_000))
        assertEquals(3, activeLineIndex(lines, 600_000))
    }

    @Test
    fun noLinesMeansNoActiveLine() {
        assertEquals(-1, activeLineIndex(emptyList(), 5_000))
    }
}
