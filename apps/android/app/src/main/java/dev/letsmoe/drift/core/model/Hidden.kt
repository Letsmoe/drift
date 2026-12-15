package dev.letsmoe.drift.core.model

import kotlinx.serialization.Serializable

/** A song the user hid, with the metadata the core cached for it. */
@Serializable
data class HiddenSong(
    val track: Track,
    val createdAt: String = "",
)

@Serializable
data class HiddenArtist(
    val id: String,
    val name: String = "",
    val createdAt: String = "",
)

/**
 * Everything the user hid, the newest first. A song counts as hidden when it is listed or when
 * any of its artists, featured ones included, is; the core applies the same rule.
 */
@Serializable
data class HiddenItems(
    val songs: List<HiddenSong> = emptyList(),
    val artists: List<HiddenArtist> = emptyList(),
) {
    val isEmpty: Boolean
        get() = songs.isEmpty() && artists.isEmpty()

    fun hides(track: Track): Boolean {
        if (songs.any { song -> song.track.videoId == track.videoId }) {
            return true
        }
        return track.artists.any { artist -> hidesArtist(artist.id) }
    }

    fun hidesArtist(artistId: String): Boolean =
        artistId.isNotEmpty() && artists.any { artist -> artist.id == artistId }

    fun withSong(track: Track): HiddenItems {
        if (songs.any { song -> song.track.videoId == track.videoId }) {
            return this
        }
        return copy(songs = listOf(HiddenSong(track)) + songs)
    }

    fun withoutSong(videoId: String): HiddenItems =
        copy(songs = songs.filter { song -> song.track.videoId != videoId })

    fun withArtist(artistId: String, name: String): HiddenItems {
        if (hidesArtist(artistId)) {
            return this
        }
        return copy(artists = listOf(HiddenArtist(artistId, name)) + artists)
    }

    fun withoutArtist(artistId: String): HiddenItems =
        copy(artists = artists.filter { artist -> artist.id != artistId })
}
