package dev.letsmoe.drift.ui.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import dev.letsmoe.drift.core.model.Item
import dev.letsmoe.drift.core.model.ItemKind

fun NavController.openAlbum(browseId: String) {
    navigate(Routes.Album(browseId))
}

fun NavController.openPlaylist(browseId: String) {
    navigate(Routes.Playlist(browseId))
}

fun NavController.openArtist(browseId: String) {
    navigate(Routes.Artist(browseId))
}

fun NavController.openRabbitHole(artistId: String) {
    navigate(Routes.RabbitHole(artistId))
}

fun NavController.openPodcast(browseId: String) {
    navigate(Routes.Podcast(browseId))
}

fun NavController.openSearch(podcasts: Boolean = false) {
    navigate(Routes.Search(podcasts))
}

/** Search where tapping a song adds it to the jam. */
fun NavController.openSearchForJam() {
    navigate(Routes.Search(jam = true))
}

fun NavController.openJam() {
    navigate(Routes.Jam) { launchSingleTop = true }
}

fun NavController.openLikedSongs() {
    navigate(Routes.LikedSongs)
}

fun NavController.openImport() {
    navigate(Routes.Import)
}

fun NavController.openLocalPlaylist(playlistId: String) {
    navigate(Routes.LocalPlaylist(playlistId))
}

fun NavController.openSmartPlaylist(playlistId: String) {
    navigate(Routes.SmartPlaylist(playlistId))
}

/** Opens the rule editor on a smart playlist, or on a blank one when [playlistId] is null. */
fun NavController.openSmartPlaylistEditor(playlistId: String? = null) {
    navigate(Routes.SmartPlaylistEditor(playlistId))
}

/** Opens a smart playlist's page in place of the editor that just made it, so back skips the editor. */
fun NavController.replaceEditorWithSmartPlaylist(playlistId: String) {
    navigate(Routes.SmartPlaylist(playlistId)) {
        popUpTo<Routes.SmartPlaylistEditor> { inclusive = true }
    }
}

fun NavController.openDownloads() {
    navigate(Routes.Downloads)
}

fun NavController.openHistory() {
    navigate(Routes.History)
}

fun NavController.openRecap() {
    navigate(Routes.Recap)
}

fun NavController.openNewReleases() {
    navigate(Routes.NewReleases) { launchSingleTop = true }
}

fun NavController.openSettings() {
    navigate(Routes.Settings)
}

fun NavController.openHidden() {
    navigate(Routes.Hidden)
}

fun NavController.openEqualizer() {
    navigate(Routes.Equalizer)
}

fun NavController.openVibe(phrase: String) {
    navigate(Routes.Vibe(phrase.trim()))
}

fun NavController.openEraRadio() {
    navigate(Routes.EraRadio)
}

/**
 * Opens the page behind a shelf item. Songs and episodes have no page: they are handed to
 * [onPlay] instead (typically `playerController.playTracks(...)`).
 */
fun NavController.openItem(item: Item, onPlay: (Item) -> Unit) {
    when (item.kind) {
        ItemKind.Song, ItemKind.Episode -> onPlay(item)
        ItemKind.Album -> openAlbum(item.id)
        ItemKind.Playlist -> openPlaylist(item.id)
        ItemKind.Artist -> openArtist(item.id)
        ItemKind.Podcast -> openPodcast(item.id)
    }
}

/** Switches the bottom tab, keeping each tab's back stack. */
fun NavController.switchToTab(route: Any) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
