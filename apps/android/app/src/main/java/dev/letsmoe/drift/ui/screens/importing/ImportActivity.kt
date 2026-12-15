package dev.letsmoe.drift.ui.screens.importing

import dev.letsmoe.drift.core.model.ImportResult

private const val RECENT_LIMIT = 3

/**
 * The items the running import handled last, newest first, for the little feed under the counter.
 * Blank names and a repeat of the newest one leave the list as it was.
 */
fun recentItems(previous: List<String>, current: String, limit: Int = RECENT_LIMIT): List<String> {
    val name = current.trim()
    if (name.isEmpty() || previous.firstOrNull() == name) {
        return previous
    }
    return (listOf(name) + previous).take(limit)
}

/** How many songs, albums, artists and podcasts the import brought over, playlists' songs included. */
fun totalBroughtOver(result: ImportResult): Int {
    val inPlaylists = result.playlists.sumOf { playlist -> playlist.matched }
    return result.liked.matched +
        result.albums.matched +
        result.artists.matched +
        result.shows.matched +
        result.plays.matched +
        inPlaylists
}

/** Whole percent for the ring's centre; never 100 before the import has really finished. */
fun percentLabel(fraction: Float, isFinished: Boolean): String {
    if (isFinished) {
        return "100%"
    }
    val percent = (fraction * 100).toInt().coerceIn(0, 99)
    return "$percent%"
}
