package dev.letsmoe.drift.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Whether a song has to meet every condition of a smart playlist or just one. */
@Serializable
enum class SmartMatch {
    @SerialName("all")
    All,

    @SerialName("any")
    Any,
}

/** The order of a smart playlist; random stays the same for a day. */
@Serializable
enum class SmartSort {
    @SerialName("mostPlayed")
    MostPlayed,

    @SerialName("recentlyPlayed")
    RecentlyPlayed,

    @SerialName("recentlyLiked")
    RecentlyLiked,

    @SerialName("random")
    Random,

    @SerialName("title")
    Title,
}

/** What one condition of a smart playlist tests; the core says which fields each kind reads. */
@Serializable
enum class SmartConditionKind {
    @SerialName("liked")
    Liked,

    @SerialName("notPlayedForDays")
    NotPlayedForDays,

    @SerialName("playedAtLeast")
    PlayedAtLeast,

    @SerialName("playedInLastDays")
    PlayedInLastDays,

    @SerialName("addedInLastDays")
    AddedInLastDays,

    @SerialName("artistIs")
    ArtistIs,

    @SerialName("artistIsNot")
    ArtistIsNot,

    @SerialName("artistPlayedUnder")
    ArtistPlayedUnder,

    @SerialName("albumIs")
    AlbumIs,

    @SerialName("durationUnder")
    DurationUnder,

    @SerialName("durationOver")
    DurationOver,

    @SerialName("inPlaylist")
    InPlaylist,

    @SerialName("notInPlaylist")
    NotInPlaylist,
}

/** The artist, album or playlist a condition is about. Artists and albums are matched by name when [id] is empty. */
@Serializable
data class SmartTarget(
    val id: String = "",
    val name: String = "",
)

@Serializable
data class SmartCondition(
    val kind: SmartConditionKind,
    val days: Int = 0,
    val count: Int = 0,
    val seconds: Int = 0,
    val target: SmartTarget? = null,
)

@Serializable
data class SmartRules(
    val match: SmartMatch = SmartMatch.All,
    val conditions: List<SmartCondition> = emptyList(),
    val sort: SmartSort = SmartSort.MostPlayed,
    val limit: Int = DEFAULT_SMART_LIMIT,
)

/** The length of a smart playlist the core uses when none is set. */
const val DEFAULT_SMART_LIMIT = 100

/** The longest a smart playlist can be. */
const val MAXIMUM_SMART_LIMIT = 500

@Serializable
data class SmartPlaylist(
    val id: String,
    val name: String = "",
    val rules: SmartRules = SmartRules(),
    val createdAt: String = "",
    val updatedAt: String = "",
)

/** A smart playlist as listed, with how many songs its rules select now. */
@Serializable
data class SmartPlaylistSummary(
    val id: String,
    val name: String = "",
    val rules: SmartRules = SmartRules(),
    val trackCount: Int = 0,
    val thumbnails: List<Thumbnail> = emptyList(),
    val updatedAt: String = "",
)

/** A smart playlist with the songs its rules select now. */
@Serializable
data class SmartPlaylistPage(
    val id: String,
    val name: String = "",
    val rules: SmartRules = SmartRules(),
    val createdAt: String = "",
    val updatedAt: String = "",
    val tracks: List<Track> = emptyList(),
)

/** A ready-made smart playlist the user can add in one tap. */
@Serializable
data class SmartPreset(
    val id: String,
    val name: String = "",
    val description: String = "",
    val rules: SmartRules = SmartRules(),
)
