package dev.letsmoe.drift.auto

import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.Track

private const val HOME_ROW_LIMIT = 8
private const val HOME_ITEMS_PER_ROW = 20
private const val RECENT_HISTORY_LIMIT = 100

/** Reads the lists of the browse tree from the core. */
class LibraryBrowser(
    private val core: DriftCore,
    private val tree: BrowseTree,
) {
    private var lastSearch: Pair<String, List<Track>>? = null

    /** The nodes inside [target], or null for a song, which has none. */
    suspend fun children(target: BrowseTarget, rootChildrenLimit: Int): List<BrowseNode>? {
        return when (target) {
            BrowseTarget.Root -> tree.rootChildren(rootChildrenLimit)
            is BrowseTarget.Song -> null
            is BrowseTarget.Folder -> folderChildren(target, rootChildrenLimit)
        }
    }

    private suspend fun folderChildren(folder: BrowseTarget.Folder, rootChildrenLimit: Int): List<BrowseNode> {
        return when (folder.kind) {
            FolderKind.Home -> homeChildren(tree.overflowFolders(rootChildrenLimit))
            FolderKind.Playlists -> tree.playlistNodes(core.playlists())
            FolderKind.Albums -> tree.albumNodes(core.savedItems())
            FolderKind.Artists -> tree.artistNodes(core.savedItems())
            FolderKind.Album -> tree.albumSongNodes(folder, core.album(folder.argument))
            else -> tree.songNodes(folder, songsOf(folder))
        }
    }

    private suspend fun homeChildren(overflow: List<FolderKind>): List<BrowseNode> {
        val rows = core.recommendedRows(HOME_ROW_LIMIT, HOME_ITEMS_PER_ROW)
        return tree.homeChildren(rows, overflow)
    }

    /** The songs of a list in play order, which is what a played item queues. */
    suspend fun songsOf(folder: BrowseTarget.Folder): List<Track> {
        return when (folder.kind) {
            FolderKind.Liked -> core.likedTracks()
            FolderKind.Downloads -> core.downloadedTracks()
            FolderKind.Recent -> tree.recentSongs(core.history("", RECENT_HISTORY_LIMIT).entries)
            FolderKind.Playlist -> core.libraryPlaylist(folder.argument).entries.map { entry -> entry.track }
            FolderKind.Album -> core.album(folder.argument).tracks
            FolderKind.Artist -> core.artist(folder.argument).topSongs
            FolderKind.Row -> tree.songsOfRow(core.recommendedRows(HOME_ROW_LIMIT, HOME_ITEMS_PER_ROW), folder.argument)
            FolderKind.Search -> searchSongs(folder.argument)
            FolderKind.Home, FolderKind.Playlists, FolderKind.Albums, FolderKind.Artists -> emptyList()
        }
    }

    suspend fun searchSongs(query: String): List<Track> {
        val cleanQuery = BrowseIds.cleanSearchQuery(query)
        val cached = lastSearch
        if (cached != null && cached.first == cleanQuery) {
            return cached.second
        }
        val songs = tree.songsOfSearch(core.search(cleanQuery).shelves)
        lastSearch = cleanQuery to songs
        return songs
    }

    /** The node a media id stands for, or null when nothing in the tree has that id. */
    suspend fun item(mediaId: String): BrowseNode? {
        return when (val target = BrowseIds.parse(mediaId)) {
            null -> null
            BrowseTarget.Root -> tree.rootNode()
            is BrowseTarget.Song -> songItem(target)
            is BrowseTarget.Folder -> folderItem(target)
        }
    }

    private suspend fun songItem(target: BrowseTarget.Song): BrowseNode? {
        val track = songsOf(target.parent).firstOrNull { candidate -> candidate.videoId == target.videoId }
        if (track == null) {
            return null
        }
        return tree.songNode(target.parent, track)
    }

    private suspend fun folderItem(folder: BrowseTarget.Folder): BrowseNode? {
        return when (folder.kind) {
            FolderKind.Playlist -> playlistItem(folder)
            FolderKind.Row -> rowItem(folder)
            FolderKind.Album -> savedItem(folder, tree.albumNodes(core.savedItems()))
            FolderKind.Artist -> savedItem(folder, tree.artistNodes(core.savedItems()))
            else -> tree.folderNode(folder.kind)
        }
    }

    private fun savedItem(folder: BrowseTarget.Folder, nodes: List<BrowseNode>): BrowseNode? {
        return nodes.firstOrNull { node -> node.mediaId == BrowseIds.folder(folder) }
    }

    private suspend fun playlistItem(folder: BrowseTarget.Folder): BrowseNode? {
        val summary = core.playlists().firstOrNull { playlist -> playlist.id == folder.argument }
        if (summary == null) {
            return null
        }
        return tree.playlistNodes(listOf(summary)).first()
    }

    private suspend fun rowItem(folder: BrowseTarget.Folder): BrowseNode? {
        val rows = core.recommendedRows(HOME_ROW_LIMIT, HOME_ITEMS_PER_ROW)
        return tree.rowNodes(rows).firstOrNull { node -> node.mediaId == BrowseIds.folder(folder) }
    }
}
