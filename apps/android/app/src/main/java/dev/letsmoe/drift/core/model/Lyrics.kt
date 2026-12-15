package dev.letsmoe.drift.core.model

import kotlinx.serialization.Serializable

/** One line of lyrics. Blank lines separate stanzas and have empty [text]. */
@Serializable
data class LyricLine(
    val text: String = "",
    /** Zero for every line of plain lyrics. */
    val startMs: Long = 0,
)

/**
 * A song found by a remembered lyric line. [snippet] is the matching line (or two); it is empty
 * for songs YouTube Music suggested whose lyrics could not be read or do not hold the line.
 */
@Serializable
data class LyricMatch(
    val track: Track,
    val snippet: String = "",
    val lineIndex: Int = 0,
    val startMs: Long = 0,
    val score: Double = 0.0,
) {
    val hasSnippet: Boolean get() = snippet.isNotEmpty()
}

/** The words of a song; [synced] lyrics carry a start time per line. */
@Serializable
data class Lyrics(
    val lines: List<LyricLine> = emptyList(),
    /** Who provided them, e.g. "LRCLIB". */
    val source: String = "",
    val synced: Boolean = false,
)
