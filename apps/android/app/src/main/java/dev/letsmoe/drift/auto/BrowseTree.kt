package dev.letsmoe.drift.auto

import dev.letsmoe.drift.core.model.HistoryEntry
import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.PlaylistSummary
import dev.letsmoe.drift.core.model.RecommendedRow
import dev.letsmoe.drift.core.model.Shelf
import dev.letsmoe.drift.core.model.Thumbnail
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.core.model.bestFor

/** Android Auto shows long lists poorly and some cars cut them off, so a folder never lists more. */
const val MAX_ITEMS_PER_FOLDER = 100

private const val ARTWORK_TARGET_PIXELS = 256

/** The root offers this many folders; cars that show fewer tabs get Recently played inside Home. */
private const val ROOT_FOLDER_COUNT = 5

/** One entry of the browse tree, free of any Media3 type so the tree can be tested on the JVM. */
data class BrowseNode(
    val mediaId: String,
    val title: String,
    val subtitle: String = "",
    val artworkUrl: String? = null,
    val isBrowsable: Boolean = false,
    val isPlayable: Boolean = false,
    val isSong: Boolean = false,
    val albumTitle: String? = null,
    val durationSeconds: Int = 0,
)

/** What to hand the core queue when a browse item is played. */
data class PlayRequest(
    val tracks: List<Track>,
    val startIndex: Int,
    val context: String,
)

/** The texts of the fixed folders. */
data class BrowseLabels(
    val home: String = "Home",
    val liked: String = "Liked songs",
    val playlists: String = "Playlists",
    val downloads: String = "Downloads",
    val recent: String = "Recently played",
    val searchResults: String = "Search results",
)

/**
 * Maps the core's lists to browse nodes and a played node back to the list to queue. The queue
 * contexts match the ones the phone UI uses, so the app shows the same list as playing.
 */
class BrowseTree(private val labels: BrowseLabels = BrowseLabels()) {
    fun rootNode(): BrowseNode = BrowseNode(mediaId = BrowseIds.ROOT, title = "Drift", isBrowsable = true)

    /** True when [rootChildrenLimit] is too small for every root folder. */
    fun foldsRecentIntoHome(rootChildrenLimit: Int): Boolean = rootChildrenLimit < ROOT_FOLDER_COUNT

    fun rootChildren(rootChildrenLimit: Int): List<BrowseNode> {
        val folders = mutableListOf(
            folderNode(FolderKind.Home),
            folderNode(FolderKind.Liked),
            folderNode(FolderKind.Playlists),
            folderNode(FolderKind.Downloads),
        )
        if (!foldsRecentIntoHome(rootChildrenLimit)) {
            folders.add(folderNode(FolderKind.Recent))
        }
        return folders.take(rootChildrenLimit.coerceAtLeast(1))
    }

    /** The fixed folders; [FolderKind.Playlist], [FolderKind.Row] and [FolderKind.Search] are built from their data. */
    fun folderNode(kind: FolderKind): BrowseNode {
        val target = BrowseTarget.Folder(kind)
        val title = when (kind) {
            FolderKind.Home -> labels.home
            FolderKind.Liked -> labels.liked
            FolderKind.Playlists -> labels.playlists
            FolderKind.Downloads -> labels.downloads
            FolderKind.Recent -> labels.recent
            FolderKind.Search -> labels.searchResults
            FolderKind.Playlist, FolderKind.Row -> ""
        }
        return BrowseNode(mediaId = BrowseIds.folder(target), title = title, isBrowsable = true)
    }

    /** Home holds the recommendation rows, with Recently played first when the root had no room for it. */
    fun homeChildren(rows: List<RecommendedRow>, includeRecent: Boolean): List<BrowseNode> {
        val nodes = mutableListOf<BrowseNode>()
        if (includeRecent) {
            nodes.add(folderNode(FolderKind.Recent))
        }
        nodes.addAll(rowNodes(rows))
        return nodes
    }

    fun rowNodes(rows: List<RecommendedRow>): List<BrowseNode> {
        return rows
            .filter { row -> row.key.isNotEmpty() && row.items.isNotEmpty() }
            .map { row -> rowNode(row) }
    }

    private fun rowNode(row: RecommendedRow): BrowseNode {
        val firstTrack = row.items.first().track
        return BrowseNode(
            mediaId = BrowseIds.row(row.key),
            title = row.title,
            artworkUrl = artworkOf(firstTrack.thumbnails),
            isBrowsable = true,
            isPlayable = true,
        )
    }

    fun playlistNodes(playlists: List<PlaylistSummary>): List<BrowseNode> {
        return playlists.take(MAX_ITEMS_PER_FOLDER).map { playlist ->
            BrowseNode(
                mediaId = BrowseIds.playlist(playlist.id),
                title = playlist.name,
                subtitle = songCountText(playlist.trackCount),
                artworkUrl = artworkOf(playlist.thumbnails),
                isBrowsable = true,
                isPlayable = true,
            )
        }
    }

    private fun songCountText(count: Int): String {
        if (count == 1) {
            return "1 song"
        }
        return "$count songs"
    }

    fun songNodes(parent: BrowseTarget.Folder, tracks: List<Track>): List<BrowseNode> {
        return tracks.take(MAX_ITEMS_PER_FOLDER).map { track -> songNode(parent, track) }
    }

    fun songNode(parent: BrowseTarget.Folder, track: Track): BrowseNode {
        return BrowseNode(
            mediaId = BrowseIds.song(parent, track.videoId),
            title = track.title,
            subtitle = track.artistNames,
            artworkUrl = artworkOf(track.thumbnails),
            isPlayable = true,
            isSong = true,
            albumTitle = track.album?.name,
            durationSeconds = track.durationSeconds,
        )
    }

    private fun artworkOf(thumbnails: List<Thumbnail>): String? {
        val thumbnail = thumbnails.bestFor(ARTWORK_TARGET_PIXELS)
        if (thumbnail == null || thumbnail.url.isEmpty()) {
            return null
        }
        return thumbnail.url
    }

    /** The queue context and start for playing [target], or null when it is not playable or not in [tracks]. */
    fun playRequest(target: BrowseTarget, tracks: List<Track>): PlayRequest? {
        if (tracks.isEmpty()) {
            return null
        }
        return when (target) {
            BrowseTarget.Root -> null
            is BrowseTarget.Folder -> PlayRequest(tracks, 0, contextOf(target))
            is BrowseTarget.Song -> playRequestFromSong(target, tracks)
        }
    }

    private fun playRequestFromSong(target: BrowseTarget.Song, tracks: List<Track>): PlayRequest? {
        val startIndex = tracks.indexOfFirst { track -> track.videoId == target.videoId }
        if (startIndex < 0) {
            return null
        }
        return PlayRequest(tracks, startIndex, contextOf(target.parent))
    }

    fun contextOf(folder: BrowseTarget.Folder): String {
        return when (folder.kind) {
            FolderKind.Home -> "home"
            FolderKind.Liked -> "liked"
            FolderKind.Playlists -> "playlists"
            FolderKind.Downloads -> "downloads"
            FolderKind.Recent -> "history"
            FolderKind.Playlist -> "library:" + folder.argument
            FolderKind.Row -> "recommend:" + folder.argument
            FolderKind.Search -> "search:" + folder.argument
        }
    }

    /** The newest play of each song, songs only: podcast episodes do not belong in a car's music list. */
    fun recentSongs(entries: List<HistoryEntry>): List<Track> {
        return entries
            .filter { entry -> entry.kind == ItemKind.Song }
            .map { entry -> entry.track }
            .distinctBy { track -> track.videoId }
    }

    fun songsOfRow(rows: List<RecommendedRow>, rowKey: String): List<Track> {
        val row = rows.firstOrNull { candidate -> candidate.key == rowKey }
        if (row == null) {
            return emptyList()
        }
        return row.items.map { item -> item.track }
    }

    /** Songs in the order the search lists them; artists, albums and podcasts are left out. */
    fun songsOfSearch(shelves: List<Shelf>): List<Track> {
        return shelves
            .flatMap { shelf -> shelf.items }
            .filter { item -> item.kind == ItemKind.Song }
            .mapNotNull { item -> item.track }
            .distinctBy { track -> track.videoId }
    }

    /** The song a voice request such as "play X" starts: the first song of the search. */
    fun topSong(shelves: List<Shelf>): Track? = songsOfSearch(shelves).firstOrNull()

    /** The part of [nodes] a client asked for with a zero-based [page] of [pageSize] items. */
    fun page(nodes: List<BrowseNode>, page: Int, pageSize: Int): List<BrowseNode> {
        if (page < 0 || pageSize <= 0) {
            return emptyList()
        }
        val skipped = (page.toLong() * pageSize).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return nodes.drop(skipped).take(pageSize)
    }
}
