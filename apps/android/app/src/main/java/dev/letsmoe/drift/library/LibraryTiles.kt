package dev.letsmoe.drift.library

import dev.letsmoe.drift.core.model.DownloadSummary
import dev.letsmoe.drift.core.model.JamState
import dev.letsmoe.drift.importing.ImportState
import dev.letsmoe.drift.importing.ImportStep
import dev.letsmoe.drift.jam.isActive
import dev.letsmoe.drift.jam.isHosting
import dev.letsmoe.drift.jam.onlineGuestCount
import java.util.Locale

/** The features pinned as tiles at the top of the Library. */
enum class LibraryTileKind {
    LikedSongs,
    Downloads,
    History,
    Recap,
    Jam,
    SmartPlaylists,
}

/** [isLive] is true while the tile has something going on (a download, a jam) that its glyph may show. */
data class LibraryTile(
    val kind: LibraryTileKind,
    val title: String,
    val subtitle: String,
    val isLive: Boolean = false,
)

/** The rarely used entries that sit in the small row under the tiles. */
enum class LibraryMoreKind {
    NewReleases,
    EraRadio,
    Import,
}

data class LibraryMoreEntry(val kind: LibraryMoreKind, val label: String)

/** The six tiles in reading order, two per row. */
fun libraryTiles(likedCount: Int, downloads: DownloadSummary, jam: JamState): List<LibraryTile> {
    return listOf(
        LibraryTile(LibraryTileKind.LikedSongs, "Liked Songs", likedTileSubtitle(likedCount)),
        LibraryTile(
            LibraryTileKind.Downloads,
            "Downloads",
            downloadsTileSubtitle(downloads),
            isLive = downloadsPending(downloads) > 0 && !downloads.paused,
        ),
        LibraryTile(LibraryTileKind.History, "History", "Day by day"),
        LibraryTile(LibraryTileKind.Recap, "Recap", "Week, month, year"),
        LibraryTile(LibraryTileKind.Jam, jamTileTitle(jam), jamTileSubtitle(jam), isLive = jam.isActive),
        LibraryTile(LibraryTileKind.SmartPlaylists, "Smart playlists", "Fill from rules"),
    )
}

fun likedTileSubtitle(likedCount: Int): String {
    if (likedCount == 0) {
        return "Songs you heart"
    }
    if (likedCount == 1) {
        return "1 song"
    }
    return String.format(Locale.US, "%,d songs", likedCount)
}

private fun downloadsPending(summary: DownloadSummary): Int = summary.queued + summary.downloading

fun downloadsTileSubtitle(summary: DownloadSummary): String {
    val pending = downloadsPending(summary)
    if (pending > 0 && summary.paused) {
        return "Paused"
    }
    if (pending > 0 && summary.blocked) {
        return "Waiting for Wi-Fi"
    }
    if (pending > 0) {
        return "Downloading $pending"
    }
    if (summary.failed > 0) {
        return "${summary.failed} failed"
    }
    if (summary.done == 0) {
        return "Play offline"
    }
    return "${summary.done} on device"
}

fun jamTileTitle(jam: JamState): String {
    if (jam.isHosting) {
        return "Your jam"
    }
    return "Jam"
}

fun jamTileSubtitle(jam: JamState): String {
    if (jam.isHosting) {
        return hostingTileSubtitle(jam)
    }
    if (jam.isActive) {
        return "You are in one"
    }
    return "Share a queue"
}

private fun hostingTileSubtitle(jam: JamState): String {
    val waiting = jam.requests.size
    if (waiting > 0) {
        return "$waiting waiting"
    }
    val online = jam.onlineGuestCount
    if (online == 0) {
        return "Nobody yet"
    }
    if (online == 1) {
        return "1 guest"
    }
    return "$online guests"
}

/** An import that is running or has finished gets a card of its own, so its progress is never hidden in a pill. */
fun showsImportStatus(importState: ImportState): Boolean {
    return importState.step == ImportStep.Running || importState.step == ImportStep.Done
}

/** New releases with something unseen get a highlighted banner instead of a pill. */
fun showsReleasesBanner(unseenReleaseCount: Int): Boolean = unseenReleaseCount > 0

/** The pills of the "More" row; whatever is shown as a banner or a status card is left out. */
fun libraryMoreEntries(unseenReleaseCount: Int, importState: ImportState): List<LibraryMoreEntry> {
    val entries = mutableListOf<LibraryMoreEntry>()
    if (!showsReleasesBanner(unseenReleaseCount)) {
        entries.add(LibraryMoreEntry(LibraryMoreKind.NewReleases, "New releases"))
    }
    entries.add(LibraryMoreEntry(LibraryMoreKind.EraRadio, "Era radio"))
    if (!showsImportStatus(importState)) {
        entries.add(LibraryMoreEntry(LibraryMoreKind.Import, "Import"))
    }
    return entries
}

/** What the releases banner says, "3 new releases from artists you follow". */
fun releasesBannerSubtitle(unseenReleaseCount: Int): String {
    if (unseenReleaseCount == 1) {
        return "1 new release from artists you follow"
    }
    return "$unseenReleaseCount new releases from artists you follow"
}
