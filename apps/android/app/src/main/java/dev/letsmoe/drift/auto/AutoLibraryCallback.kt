package dev.letsmoe.drift.auto

import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ConnectionResult
import androidx.media3.session.MediaSession.ControllerInfo
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionCommands
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.ItemKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.guava.future

/**
 * Lets Android Auto (and any other media browser) browse the library and start playback. Playing
 * an item sets the Go queue, which is also what the phone UI shows; the player only follows the
 * queue (see QueuePlayer and QueuePlaybackDriver).
 */
@androidx.annotation.OptIn(UnstableApi::class)
class AutoLibraryCallback(
    private val core: DriftCore,
    private val libraryBrowser: LibraryBrowser,
    private val tree: BrowseTree,
    private val actions: AutoPlayerActions,
    private val scope: CoroutineScope,
) : MediaLibrarySession.Callback {
    // Cars announce how many root tabs they show; until then every folder is offered.
    private var rootChildrenLimit = Int.MAX_VALUE

    override fun onConnect(session: MediaSession, controller: ControllerInfo): ConnectionResult {
        val sessionCommands = withActionCommands(ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS)
        val result = ConnectionResult.AcceptedResultBuilder(session, controller).setAvailableSessionCommands(sessionCommands)
        if (!session.isMediaNotificationController(controller)) {
            result.setMediaButtonPreferences(actions.currentButtons())
        }
        return result.build()
    }

    private fun withActionCommands(defaults: SessionCommands): SessionCommands {
        val builder = defaults.buildUpon()
        for (command in actions.sessionCommands) {
            builder.add(command)
        }
        return builder.build()
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        if (actions.perform(customCommand.customAction)) {
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
        return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
    }

    // Browsing

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        if (params != null && params.isRecent) {
            // Media resumption from the system UI is not supported.
            return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_NOT_SUPPORTED))
        }
        rememberRootChildrenLimit(params)
        return Futures.immediateFuture(LibraryResult.ofItem(tree.rootNode().toMediaItem(), params))
    }

    private fun rememberRootChildrenLimit(params: LibraryParams?) {
        if (params == null) {
            return
        }
        val announcedLimit = params.extras.getInt(MediaConstants.EXTRAS_KEY_ROOT_CHILDREN_LIMIT, 0)
        if (announcedLimit > 0) {
            rootChildrenLimit = announcedLimit
        }
    }

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        return scope.future { itemResult(mediaId) }
    }

    private suspend fun itemResult(mediaId: String): LibraryResult<MediaItem> {
        val node = attempt { libraryBrowser.item(mediaId) }
        if (node == null) {
            return LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }
        return LibraryResult.ofItem(node.toMediaItem(), null)
    }

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        return scope.future { childrenResult(parentId, page, pageSize, params) }
    }

    private suspend fun childrenResult(
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): LibraryResult<ImmutableList<MediaItem>> {
        val target = BrowseIds.parse(parentId)
        if (target == null) {
            return LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }
        val nodes = attempt { libraryBrowser.children(target, rootChildrenLimit) }
        if (nodes == null) {
            return LibraryResult.ofError(SessionError.ERROR_IO)
        }
        return LibraryResult.ofItemList(tree.page(nodes, page, pageSize).map { node -> node.toMediaItem() }, params)
    }

    // Search

    override fun onSearch(
        session: MediaLibrarySession,
        browser: ControllerInfo,
        query: String,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> {
        return scope.future { searchResult(session, browser, query, params) }
    }

    private suspend fun searchResult(
        session: MediaLibrarySession,
        controller: ControllerInfo,
        query: String,
        params: LibraryParams?,
    ): LibraryResult<Void> {
        val songs = attempt { libraryBrowser.searchSongs(query) }
        if (songs == null) {
            return LibraryResult.ofError(SessionError.ERROR_IO)
        }
        session.notifySearchResultChanged(controller, query, songs.size, params)
        return LibraryResult.ofVoid()
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        return scope.future { searchResultItems(query, page, pageSize, params) }
    }

    private suspend fun searchResultItems(
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): LibraryResult<ImmutableList<MediaItem>> {
        val songs = attempt { libraryBrowser.searchSongs(query) }
        if (songs == null) {
            return LibraryResult.ofError(SessionError.ERROR_IO)
        }
        val folder = BrowseTarget.Folder(FolderKind.Search, BrowseIds.cleanSearchQuery(query))
        val nodes = tree.page(tree.songNodes(folder, songs), page, pageSize)
        return LibraryResult.ofItemList(nodes.map { node -> node.toMediaItem() }, params)
    }

    // Playing

    /**
     * Auto sends the id of a browse item, or an empty id with a search query for voice requests.
     * Either sets the Go queue; the list handed back stays empty because QueuePlayer ignores
     * media items and the driver loads the queue's current entry.
     */
    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: ControllerInfo,
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaItemsWithStartPosition> {
        return scope.future {
            val requested = mediaItems.firstOrNull()
            if (requested != null) {
                startPlayback(requested)
            }
            MediaItemsWithStartPosition(emptyList(), C.INDEX_UNSET, C.TIME_UNSET)
        }
    }

    private suspend fun startPlayback(requested: MediaItem) {
        if (requested.mediaId.isNotEmpty()) {
            playBrowseItem(requested.mediaId)
            return
        }
        val query = requested.requestMetadata.searchQuery
        if (query.isNullOrBlank()) {
            resumeOrPlayLiked()
            return
        }
        playTopSongOf(query)
    }

    private suspend fun playBrowseItem(mediaId: String) {
        val target = BrowseIds.parse(mediaId)
        if (target == null) {
            throw IllegalArgumentException("Unknown media id $mediaId")
        }
        val songs = libraryBrowser.songsOf(folderToQueue(target))
        val request = tree.playRequest(target, songs)
        if (request == null) {
            throw IllegalArgumentException("Nothing to play for $mediaId")
        }
        core.queuePlay(request.tracks, ItemKind.Song, startIndexOf(target, request), request.context)
    }

    private fun folderToQueue(target: BrowseTarget): BrowseTarget.Folder {
        return when (target) {
            is BrowseTarget.Folder -> target
            is BrowseTarget.Song -> target.parent
            BrowseTarget.Root -> throw IllegalArgumentException("The root is not playable")
        }
    }

    // A whole list starts at a random song while shuffle is on, like the phone does.
    private fun startIndexOf(target: BrowseTarget, request: PlayRequest): Int {
        if (target is BrowseTarget.Folder && core.queueState.value.shuffle) {
            return request.tracks.indices.random()
        }
        return request.startIndex
    }

    private suspend fun playTopSongOf(query: String) {
        val cleanQuery = BrowseIds.cleanSearchQuery(query)
        val topSong = tree.topSong(core.search(cleanQuery).shelves)
        if (topSong == null) {
            throw NoSuchElementException("No song found for $cleanQuery")
        }
        core.queuePlay(listOf(topSong), ItemKind.Song, 0, "search:$cleanQuery")
    }

    // "Play music" without a name: continue the queue, or start with the liked songs.
    private suspend fun resumeOrPlayLiked() {
        if (core.queueState.value.currentEntry != null) {
            return
        }
        val liked = BrowseTarget.Folder(FolderKind.Liked)
        val songs = libraryBrowser.songsOf(liked)
        if (songs.isEmpty()) {
            throw NoSuchElementException("Nothing to resume")
        }
        core.queuePlay(songs, ItemKind.Song, 0, tree.contextOf(liked))
    }

    // A failed catalog call is an error result for the car, never a crash of the service.
    private suspend fun <T> attempt(block: suspend () -> T): T? {
        try {
            return block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return null
        }
    }
}
