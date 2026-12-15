package dev.letsmoe.drift.lyrics

import dev.letsmoe.drift.core.model.LyricLine

/**
 * Index of the last line that has started at [positionMs], or -1 before the first line.
 * [lines] must be sorted by start time, as the core delivers them.
 */
fun activeLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
    var low = 0
    var high = lines.lastIndex
    var activeIndex = -1
    while (low <= high) {
        val middle = (low + high) / 2
        if (lines[middle].startMs <= positionMs) {
            activeIndex = middle
            low = middle + 1
        } else {
            high = middle - 1
        }
    }
    return activeIndex
}
