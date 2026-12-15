package dev.letsmoe.drift.ui.navigation

import kotlinx.serialization.Serializable

/** Type-safe navigation destinations. Ids are YouTube browse IDs, except LocalPlaylist (library playlist id). */
object Routes {
    @Serializable
    data object Home

    /**
     * Search as a page; [podcasts] searches shows and episodes instead of music. With [jam], tapping
     * a song adds it to the jam instead of playing it.
     */
    @Serializable
    data class Search(val podcasts: Boolean = false, val jam: Boolean = false)

    @Serializable
    data object Discover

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

    /** A chain of related artists, started at the artist with this browse ID. */
    @Serializable
    data class RabbitHole(val artistId: String)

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

    /** Every new album and single of followed and loved artists, grouped by how recently Drift saw them. */
    @Serializable
    data object NewReleases

    @Serializable
    data object Jam

    /** The songs and artists the user hid, with the way to take them back. */
    @Serializable
    data object Hidden

    /** The equaliser: presets, five band sliders and the curve they make. */
    @Serializable
    data object Equalizer

    /** A mix made from a free-text mood such as "rainy sunday". */
    @Serializable
    data class Vibe(val phrase: String)

    /** Era radio for a genre: pick a genre and a decade. */
    @Serializable
    data object EraRadio
}
