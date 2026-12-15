package dev.letsmoe.drift.share

import dev.letsmoe.drift.core.model.LyricLine

const val MAX_SHARE_LINES = 4

/**
 * A run of consecutive sung lines of a song, as indices into its lyric lines. Blank lines only
 * separate stanzas: they are never selected themselves but may lie inside the run.
 */
data class LineSelection(val firstIndex: Int, val lastIndex: Int) {
    fun contains(index: Int): Boolean = index in firstIndex..lastIndex
}

private fun isSung(lines: List<LyricLine>, index: Int): Boolean =
    index in lines.indices && lines[index].text.isNotBlank()

/** The nearest sung line from [from] (exclusive) in direction [step], which is 1 or -1. */
private fun nextSungIndex(lines: List<LyricLine>, from: Int, step: Int): Int? {
    var index = from + step
    while (index in lines.indices) {
        if (isSung(lines, index)) {
            return index
        }
        index += step
    }
    return null
}

/** How many sung lines [selection] covers. */
fun sungLineCount(lines: List<LyricLine>, selection: LineSelection): Int =
    (selection.firstIndex..selection.lastIndex).count { index -> isSung(lines, index) }

/** The text of the selected lines, in order, without the blank lines between stanzas. */
fun selectedTexts(lines: List<LyricLine>, selection: LineSelection): List<String> =
    (selection.firstIndex..selection.lastIndex)
        .filter { index -> isSung(lines, index) }
        .map { index -> lines[index].text.trim() }

/** The selection of just the line at [index], or null when it is out of range or blank. */
fun selectionOf(lines: List<LyricLine>, index: Int): LineSelection? {
    if (!isSung(lines, index)) {
        return null
    }
    return LineSelection(index, index)
}

/**
 * What tapping the line at [tappedIndex] does to [current]: a line next to the run extends it
 * (up to [MAX_SHARE_LINES]), an end line of a longer run is taken off again, the only line of a
 * run clears it, and any other line starts a new run. Blank lines change nothing.
 */
fun toggleLine(lines: List<LyricLine>, current: LineSelection?, tappedIndex: Int): LineSelection? {
    if (!isSung(lines, tappedIndex)) {
        return current
    }
    if (current == null) {
        return selectionOf(lines, tappedIndex)
    }
    if (sungLineCount(lines, current) == 1 && tappedIndex == current.firstIndex) {
        return null
    }
    val shrunk = shrinkAt(lines, current, tappedIndex)
    if (shrunk != null) {
        return shrunk
    }
    val extended = extendTo(lines, current, tappedIndex)
    if (extended != null) {
        return extended
    }
    return selectionOf(lines, tappedIndex)
}

// Taking off an end line of a run with more than one line.
private fun shrinkAt(lines: List<LyricLine>, current: LineSelection, tappedIndex: Int): LineSelection? {
    if (tappedIndex == current.lastIndex) {
        val newLast = nextSungIndex(lines, current.lastIndex, -1)
        if (newLast == null) {
            return null
        }
        return LineSelection(current.firstIndex, newLast)
    }
    if (tappedIndex == current.firstIndex) {
        val newFirst = nextSungIndex(lines, current.firstIndex, 1)
        if (newFirst == null) {
            return null
        }
        return LineSelection(newFirst, current.lastIndex)
    }
    return null
}

// Adding the sung line just before or just after the run, while there is room.
private fun extendTo(lines: List<LyricLine>, current: LineSelection, tappedIndex: Int): LineSelection? {
    if (sungLineCount(lines, current) >= MAX_SHARE_LINES) {
        return null
    }
    if (tappedIndex == nextSungIndex(lines, current.lastIndex, 1)) {
        return LineSelection(current.firstIndex, tappedIndex)
    }
    if (tappedIndex == nextSungIndex(lines, current.firstIndex, -1)) {
        return LineSelection(tappedIndex, current.lastIndex)
    }
    return null
}
