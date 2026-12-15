package dev.letsmoe.drift.core.model

import kotlinx.serialization.Serializable

/** One line of lyrics. Blank lines separate stanzas and have empty [text]. */
@Serializable
data class LyricLine(
    val text: String = "",
    /** Zero for every line of plain lyrics. */
    val startMs: Long = 0,
)

/** The words of a song; [synced] lyrics carry a start time per line. */
@Serializable
data class Lyrics(
    val lines: List<LyricLine> = emptyList(),
    /** Who provided them, e.g. "LRCLIB". */
    val source: String = "",
    val synced: Boolean = false,
)
