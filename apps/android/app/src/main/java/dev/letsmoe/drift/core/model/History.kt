package dev.letsmoe.drift.core.model

import kotlinx.serialization.Serializable

/** One entry of the listening history: [playCount] consecutive plays of [track], the newest one [playedAt]. */
@Serializable
data class HistoryEntry(
    /** Identifies the newest of the collapsed plays; unique per entry. */
    val playId: Long,
    val track: Track,
    val kind: ItemKind = ItemKind.Song,
    /** ISO 8601 instant, e.g. "2026-03-01T12:01:00.000Z". */
    val playedAt: String,
    val progressSeconds: Int = 0,
    val completed: Boolean = false,
    val playCount: Int = 1,
)

/** One page of the history, the newest play first; [cursor] is empty after the last page. */
@Serializable
data class HistoryPage(
    val entries: List<HistoryEntry> = emptyList(),
    val cursor: String = "",
)
