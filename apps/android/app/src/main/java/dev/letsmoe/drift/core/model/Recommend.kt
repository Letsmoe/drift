package dev.letsmoe.drift.core.model

import kotlinx.serialization.Serializable

@Serializable
data class Reason(
    val kind: String = "",
    val entityId: String = "",
    val entityName: String = "",
    val text: String = "",
)

@Serializable
data class RecommendedItem(
    val track: Track,
    val source: String = "",
    val reason: Reason = Reason(),
    val score: Double = 0.0,
)

@Serializable
data class RecommendedRow(
    val key: String = "",
    val title: String = "",
    val reason: Reason = Reason(),
    val items: List<RecommendedItem> = emptyList(),
)

/** What the user told the recommender about a track; [None] takes an earlier verdict back. */
enum class Feedback(val wireName: String) {
    More("more"),
    Less("less"),
    None("none"),
}

/** The stored verdict on one track, as the core reports it: [kind] is "more" or "less". */
@Serializable
data class TrackFeedback(
    val kind: String = "",
    val count: Int = 0,
) {
    val verdict: Feedback
        get() = Feedback.entries.firstOrNull { feedback -> feedback.wireName == kind } ?: Feedback.None
}
