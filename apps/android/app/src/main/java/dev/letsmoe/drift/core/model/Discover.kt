package dev.letsmoe.drift.core.model

import kotlinx.serialization.Serializable

/**
 * The stretch of a track Discover plays. [source] is "heatmap" when YouTube's most replayed curve
 * picked it and "estimate" when it is a guess from the track's length.
 */
@Serializable
data class PreviewSegment(
    val videoId: String = "",
    val startSeconds: Double = 0.0,
    val lengthSeconds: Double = 30.0,
    val source: String = "",
)

/** One song to preview: the recommendation and the stretch of it to play. */
@Serializable
data class DiscoverItem(
    val item: RecommendedItem,
    val preview: PreviewSegment = PreviewSegment(),
) {
    val track: Track
        get() = item.track
}
