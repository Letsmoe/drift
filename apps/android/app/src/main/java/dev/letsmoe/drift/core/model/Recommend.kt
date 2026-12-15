package dev.letsmoe.drift.core.model

import kotlinx.serialization.Serializable

@Serializable
data class Reason(
    val kind: String = "",
    val entityId: String = "",
    val entityName: String = "",
    val text: String = "",
) {
    /** The part of the day behind a "Your evening mix" reason; null for every other reason. */
    val daypart: Daypart?
        get() {
            if (kind != DAYPART_REASON_KIND) {
                return null
            }
            return Daypart.entries.firstOrNull { daypart -> daypart.wireName == entityId }
        }

    /** Whether this is a "Deep cuts from X" reason: unplayed album tracks of a favourite artist. */
    val isDeepCuts: Boolean
        get() = kind == DEEP_CUTS_REASON_KIND
}

private const val DAYPART_REASON_KIND = "daypart"
private const val DEEP_CUTS_REASON_KIND = "deepcuts"

/** The parts of the user's local day the core names mixes after. */
enum class Daypart(val wireName: String) {
    Morning("morning"),
    Day("day"),
    Evening("evening"),
    Night("night"),
}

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

/**
 * How recommendations and autoplay lean, as the core stores it. Both numbers are in -1..1 and 0 is
 * neutral: [novelty] goes from familiar (-1) to new (1), [energy] from calm (-1) to energetic (1).
 */
@Serializable
data class Steering(
    val novelty: Double = 0.0,
    val energy: Double = 0.0,
) {
    val isNeutral: Boolean
        get() = novelty == 0.0 && energy == 0.0
}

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
