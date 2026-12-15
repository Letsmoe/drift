package dev.letsmoe.drift.ui.navigation

import kotlinx.serialization.Serializable

/** Type-safe navigation destinations. Ids are YouTube browse IDs, except LocalPlaylist (library playlist id). */
object Routes {
    @Serializable
    data object Home

    /** Search as a page; [podcasts] searches shows and episodes instead of music. */
    @Serializable
    data class Search(val podcasts: Boolean = false)

    @Serializable
    data object Podcasts

    @Serializable
    data object Library

    @Serializable
    data class Album(val id: String)

    @Serializable
    data class Playlist(val id: String)

    @Serializable
    data class Artist(val id: String)

    @Serializable
    data class Podcast(val id: String)

    @Serializable
    data object LikedSongs

    @Serializable
    data object Import

    @Serializable
    data class LocalPlaylist(val id: String)

    @Serializable
    data class SmartPlaylist(val id: String)

    /** The rule editor; [id] is the smart playlist to edit, or null to make a new one. */
    @Serializable
    data class SmartPlaylistEditor(val id: String? = null)

    @Serializable
    data object Downloads

    @Serializable
    data object History

    @Serializable
    data object Recap

    @Serializable
    data object Settings
}
