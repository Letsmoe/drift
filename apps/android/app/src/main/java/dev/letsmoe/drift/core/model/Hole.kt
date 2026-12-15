package dev.letsmoe.drift.core.model

import kotlinx.serialization.Serializable

/** One stop of a rabbit hole: an artist, a few of their top songs and the related artists it could have been. */
@Serializable
data class HoleStep(
    val artist: Item,
    val tracks: List<Track> = emptyList(),
    /** The related artists this step offered, [artist] among them at index [chosen]. */
    val candidates: List<Item> = emptyList(),
    val chosen: Int = 0,
)

/** A chain of related artists, started from one artist. */
@Serializable
data class Hole(
    val id: String = "",
    val steps: List<HoleStep> = emptyList(),
    /** True when the last artist has no unvisited related artist, so the chain cannot grow. */
    val ended: Boolean = false,
) {
    /** The queue context a played hole carries. */
    val queueContext: String
        get() = "hole:$id"
}
