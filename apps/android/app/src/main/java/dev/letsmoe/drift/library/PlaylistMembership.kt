package dev.letsmoe.drift.library

/** Which songs each of the user's playlists holds, by video ID. Immutable: every change returns a new value. */
data class PlaylistMembership(val videoIdsByPlaylist: Map<String, Set<String>> = emptyMap()) {

    fun contains(playlistId: String, videoId: String): Boolean =
        videoIdsByPlaylist[playlistId].orEmpty().contains(videoId)

    /** The [videoIds] the playlist does not hold yet, in the order given and without repeats. */
    fun missingFrom(playlistId: String, videoIds: List<String>): List<String> =
        videoIds.distinct().filter { videoId -> !contains(playlistId, videoId) }

    fun containsAll(playlistId: String, videoIds: List<String>): Boolean =
        videoIds.isNotEmpty() && missingFrom(playlistId, videoIds).isEmpty()

    fun isInAnyPlaylist(videoId: String): Boolean =
        videoIdsByPlaylist.values.any { videoIds -> videoId in videoIds }

    fun withAdded(playlistId: String, videoIds: Collection<String>): PlaylistMembership {
        val grown = videoIdsByPlaylist[playlistId].orEmpty() + videoIds
        return PlaylistMembership(videoIdsByPlaylist + (playlistId to grown))
    }

    fun withRemoved(playlistId: String, videoIds: Collection<String>): PlaylistMembership {
        val shrunk = videoIdsByPlaylist[playlistId].orEmpty() - videoIds.toSet()
        return PlaylistMembership(videoIdsByPlaylist + (playlistId to shrunk))
    }

    fun withoutPlaylist(playlistId: String): PlaylistMembership =
        PlaylistMembership(videoIdsByPlaylist - playlistId)
}
