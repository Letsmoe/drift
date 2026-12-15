package dev.letsmoe.drift.core.model

import kotlinx.serialization.Serializable

/** The calendar period a recap covers; [wireName] is what the core's `Recap` expects. */
enum class RecapPeriod(val wireName: String) {
    Week("week"),
    Month("month"),
    Year("year"),
}

/** What was listened to in one period. Time counts how far each play got, not the track lengths. */
@Serializable
data class RecapTotals(
    val listeningSeconds: Long = 0,
    val plays: Int = 0,
    val distinctSongs: Int = 0,
    val distinctArtists: Int = 0,
)

@Serializable
data class RecapSong(
    val track: Track,
    val listeningSeconds: Long = 0,
    val playCount: Int = 0,
)

@Serializable
data class RecapArtist(
    val artist: Artist,
    /** The cover of the artist's most listened song. */
    val thumbnails: List<Thumbnail> = emptyList(),
    val listeningSeconds: Long = 0,
    val playCount: Int = 0,
)

@Serializable
data class RecapAlbum(
    val album: Album,
    val artists: List<Artist> = emptyList(),
    val thumbnails: List<Thumbnail> = emptyList(),
    val listeningSeconds: Long = 0,
    val playCount: Int = 0,
) {
    val artistNames: String
        get() = artists.joinToString(", ") { artist -> artist.name }
}

/** The listening of one local calendar day. */
@Serializable
data class RecapDay(
    /** The local day as "2026-03-01". */
    val date: String,
    val listeningSeconds: Long = 0,
    val plays: Int = 0,
)

/**
 * The listening of one period next to the period before it. [since] is inclusive, [until]
 * exclusive, both RFC 3339 with the offset of the time zone the recap was asked for.
 */
@Serializable
data class Recap(
    val since: String,
    val until: String,
    val previousSince: String = "",
    val previousUntil: String = "",
    val totals: RecapTotals = RecapTotals(),
    val previous: RecapTotals = RecapTotals(),
    val topSongs: List<RecapSong> = emptyList(),
    val topArtists: List<RecapArtist> = emptyList(),
    val topAlbums: List<RecapAlbum> = emptyList(),
    /** Days with any listening, oldest first. */
    val days: List<RecapDay> = emptyList(),
    val busiestDay: RecapDay? = null,
)
