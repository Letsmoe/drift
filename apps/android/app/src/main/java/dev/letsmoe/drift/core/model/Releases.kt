package dev.letsmoe.drift.core.model

import kotlinx.serialization.Serializable

/**
 * An album or single of an artist the user follows or loves. [firstSeenAt] is when Drift first saw
 * it, which is what makes it new; [seen] is true once the user looked at it.
 */
@Serializable
data class NewRelease(
    /** The album's browse ID. */
    val id: String,
    /** "album" or "single". */
    val kind: String = "album",
    val title: String = "",
    val artistId: String = "",
    val artistName: String = "",
    /** 0 when YouTube gave none. */
    val year: Int = 0,
    val thumbnails: List<Thumbnail> = emptyList(),
    val firstSeenAt: String = "",
    val seen: Boolean = false,
)
