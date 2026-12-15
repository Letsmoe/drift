package dev.letsmoe.drift.auto

import dev.letsmoe.drift.core.model.AlbumPage
import dev.letsmoe.drift.core.model.HistoryEntry
import dev.letsmoe.drift.core.model.Item
import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.PlaylistSummary
import dev.letsmoe.drift.core.model.RecommendedRow
import dev.letsmoe.drift.core.model.SavedItem
import dev.letsmoe.drift.core.model.Shelf
import dev.letsmoe.drift.core.model.Thumbnail
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.core.model.bestFor

/** Android Auto shows long lists poorly and some cars cut them off, so a folder never lists more. */
const val MAX_ITEMS_PER_FOLDER = 100

private const val ARTWORK_TARGET_PIXELS = 256

/** The root's folders in priority order; cars that show fewer tabs get the last ones inside Home. */
private val ROOT_FOLDERS = listOf(
    FolderKind.Home,
    FolderKind.Liked,
    FolderKind.Playlists,
    FolderKind.Downloads,
    FolderKind.Recent,
    FolderKind.Albums,
    FolderKind.Artists,
)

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
    val albums: String = "Albums",
    val artists: String = "Artists",
    val searchResults: String = "Search results",
)

/**
 * Maps the core's lists to browse nodes and a played node back to the list to queue. The queue
 * contexts match the ones the phone UI uses, so the app shows the same list as playing.
 */
class BrowseTree(private val labels: BrowseLabels = BrowseLabels()) {
    fun rootNode(): BrowseNode = BrowseNode(mediaId = BrowseIds.ROOT, title = "Drift", isBrowsable = true)

    /** The folders that do not fit into a root of [rootChildrenLimit] tabs; Home lists them instead. */
    fun overflowFolders(rootChildrenLimit: Int): List<FolderKind> {
        return ROOT_FOLDERS.drop(rootTabCount(rootChildrenLimit))
    }

    fun rootChildren(rootChildrenLimit: Int): List<BrowseNode> {
        return ROOT_FOLDERS.take(rootTabCount(rootChildrenLimit)).map { kind -> folderNode(kind) }
    }

    private fun rootTabCount(rootChildrenLimit: Int): Int = rootChildrenLimit.coerceAtLeast(1)

    /** The fixed folders; [FolderKind.Playlist], [FolderKind.Row] and [FolderKind.Search] are built from their data. */
    fun folderNode(kind: FolderKind): BrowseNode {
        val target = BrowseTarget.Folder(kind)
        val title = when (kind) {
            FolderKind.Home -> labels.home
            FolderKind.Liked -> labels.liked
            FolderKind.Playlists -> labels.playlists
            FolderKind.Downloads -> labels.downloads
            FolderKind.Recent -> labels.recent
            FolderKind.Albums -> labels.albums
            FolderKind.Artists -> labels.artists
            FolderKind.Search -> labels.searchResults
            FolderKind.Playlist, FolderKind.Album, FolderKind.Artist, FolderKind.Row -> ""
        }
        return BrowseNode(mediaId = BrowseIds.folder(target), title = title, isBrowsable = true)
    }

    /** Home holds the recommendation rows, after the folders the root had no room for. */
    fun homeChildren(rows: List<RecommendedRow>, overflow: List<FolderKind>): List<BrowseNode> {
        val nodes = overflow.map { kind -> folderNode(kind) }.toMutableList()
        nodes.addAll(rowNodes(rows))
        return nodes
    }

    /** Saved albums, newest save first as the core lists them. */
    fun albumNodes(saved: List<SavedItem>): List<BrowseNode> {
        return savedNodes(saved, ItemKind.Album, FolderKind.Album)
    }

    /** Followed artists; playing one queues its top songs. */
    fun artistNodes(saved: List<SavedItem>): List<BrowseNode> {
        return savedNodes(saved, ItemKind.Artist, FolderKind.Artist)
    }

    private fun savedNodes(saved: List<SavedItem>, kind: ItemKind, folderKind: FolderKind): List<BrowseNode> {
        return saved
            .map { savedItem -> savedItem.item }
            .filter { item -> item.kind == kind && item.id.isNotEmpty() }
            .distinctBy { item -> item.id }
            .take(MAX_ITEMS_PER_FOLDER)
            .map { item -> savedNode(item, folderKind) }
    }

    private fun savedNode(item: Item, folderKind: FolderKind): BrowseNode {
        return BrowseNode(
            mediaId = BrowseIds.folder(BrowseTarget.Folder(folderKind, item.id)),
            title = item.title,
            subtitle = item.subtitle,
            artworkUrl = artworkOf(item.thumbnails),
            isBrowsable = true,
            isPlayable = true,
        )
    }

    /** An album's songs; its rows often carry no cover of their own, so the album's cover stands in. */
    fun albumSongNodes(parent: BrowseTarget.Folder, page: AlbumPage): List<BrowseNode> {
        val albumCover = artworkOf(page.thumbnails)
        return page.tracks.take(MAX_ITEMS_PER_FOLDER).map { track ->
            val node = songNode(parent, track)
            if (node.artworkUrl == null) {
                node.copy(artworkUrl = albumCover)
            } else {
                node
            }
        }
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
            FolderKind.Albums -> "albums"
            FolderKind.Artists -> "artists"
            FolderKind.Playlist -> "library:" + folder.argument
            FolderKind.Album -> "album:" + folder.argument
            FolderKind.Artist -> "artist:" + folder.argument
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
