package dev.letsmoe.drift.auto

/** The lists a browsable media id can stand for. */
enum class FolderKind {
    Home,
    Liked,
    Playlists,
    Downloads,
    Recent,
    Albums,
    Artists,
    Playlist,
    Album,
    Artist,
    Row,
    Search,
}

/** What a media id of the browse tree points at. */
sealed interface BrowseTarget {
    data object Root : BrowseTarget

    /** [argument] is the playlist, album or artist id, the row key or the search query, empty for the fixed folders. */
    data class Folder(val kind: FolderKind, val argument: String = "") : BrowseTarget

    data class Song(val parent: Folder, val videoId: String) : BrowseTarget
}

/**
 * Media ids of the browse tree. Folders are `home`, `liked`, `playlists`, `downloads`, `recent`,
 * `albums`, `artists`, `playlist:<id>`, `album:<id>`, `artist:<id>`, `row:<key>` and `search:<query>`;
 * a song is its folder's id, a `|` and its video id, so playing it knows which list to queue.
 */
object BrowseIds {
    const val ROOT = "root"
    const val HOME = "home"
    const val LIKED = "liked"
    const val PLAYLISTS = "playlists"
    const val DOWNLOADS = "downloads"
    const val RECENT = "recent"
    const val ALBUMS = "albums"
    const val ARTISTS = "artists"

    private const val PLAYLIST_PREFIX = "playlist:"
    private const val ALBUM_PREFIX = "album:"
    private const val ARTIST_PREFIX = "artist:"
    private const val ROW_PREFIX = "row:"
    private const val SEARCH_PREFIX = "search:"
    private const val SONG_SEPARATOR = '|'

    fun folder(folder: BrowseTarget.Folder): String {
        return when (folder.kind) {
            FolderKind.Home -> HOME
            FolderKind.Liked -> LIKED
            FolderKind.Playlists -> PLAYLISTS
            FolderKind.Downloads -> DOWNLOADS
            FolderKind.Recent -> RECENT
            FolderKind.Albums -> ALBUMS
            FolderKind.Artists -> ARTISTS
            FolderKind.Playlist -> PLAYLIST_PREFIX + folder.argument
            FolderKind.Album -> ALBUM_PREFIX + folder.argument
            FolderKind.Artist -> ARTIST_PREFIX + folder.argument
            FolderKind.Row -> ROW_PREFIX + folder.argument
            FolderKind.Search -> SEARCH_PREFIX + folder.argument
        }
    }

    fun playlist(playlistId: String): String = PLAYLIST_PREFIX + playlistId

    fun album(albumId: String): String = ALBUM_PREFIX + albumId

    fun artist(artistId: String): String = ARTIST_PREFIX + artistId

    fun row(rowKey: String): String = ROW_PREFIX + rowKey

    fun search(query: String): String = SEARCH_PREFIX + cleanSearchQuery(query)

    fun song(parent: BrowseTarget.Folder, videoId: String): String = folder(parent) + SONG_SEPARATOR + videoId

    /** The separator would be read as the start of a video id, so queries never contain it. */
    fun cleanSearchQuery(query: String): String = query.trim().replace(SONG_SEPARATOR, ' ')

    /** Null for ids that are not part of the tree. */
    fun parse(mediaId: String): BrowseTarget? {
        if (mediaId == ROOT) {
            return BrowseTarget.Root
        }
        val separatorIndex = mediaId.lastIndexOf(SONG_SEPARATOR)
        if (separatorIndex < 0) {
            return parseFolder(mediaId)
        }
        val videoId = mediaId.substring(separatorIndex + 1)
        val parent = parseFolder(mediaId.substring(0, separatorIndex))
        if (parent == null || videoId.isEmpty()) {
            return null
        }
        return BrowseTarget.Song(parent, videoId)
    }

    private fun parseFolder(mediaId: String): BrowseTarget.Folder? {
        return when {
            mediaId == HOME -> BrowseTarget.Folder(FolderKind.Home)
            mediaId == LIKED -> BrowseTarget.Folder(FolderKind.Liked)
            mediaId == PLAYLISTS -> BrowseTarget.Folder(FolderKind.Playlists)
            mediaId == DOWNLOADS -> BrowseTarget.Folder(FolderKind.Downloads)
            mediaId == RECENT -> BrowseTarget.Folder(FolderKind.Recent)
            mediaId == ALBUMS -> BrowseTarget.Folder(FolderKind.Albums)
            mediaId == ARTISTS -> BrowseTarget.Folder(FolderKind.Artists)
            mediaId.startsWith(PLAYLIST_PREFIX) -> folderWithArgument(FolderKind.Playlist, mediaId.removePrefix(PLAYLIST_PREFIX))
            mediaId.startsWith(ALBUM_PREFIX) -> folderWithArgument(FolderKind.Album, mediaId.removePrefix(ALBUM_PREFIX))
            mediaId.startsWith(ARTIST_PREFIX) -> folderWithArgument(FolderKind.Artist, mediaId.removePrefix(ARTIST_PREFIX))
            mediaId.startsWith(ROW_PREFIX) -> folderWithArgument(FolderKind.Row, mediaId.removePrefix(ROW_PREFIX))
            mediaId.startsWith(SEARCH_PREFIX) -> folderWithArgument(FolderKind.Search, mediaId.removePrefix(SEARCH_PREFIX))
            else -> null
        }
    }

    private fun folderWithArgument(kind: FolderKind, argument: String): BrowseTarget.Folder? {
        if (argument.isEmpty()) {
            return null
        }
        return BrowseTarget.Folder(kind, argument)
    }
}
