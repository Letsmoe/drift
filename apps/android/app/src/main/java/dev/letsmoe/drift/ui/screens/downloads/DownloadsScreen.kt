package dev.letsmoe.drift.ui.screens.downloads

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import dev.letsmoe.drift.core.model.CollectionKind
import dev.letsmoe.drift.core.model.DownloadCollection
import dev.letsmoe.drift.core.model.DownloadItem
import dev.letsmoe.drift.core.model.DownloadStatus
import dev.letsmoe.drift.core.model.SmartDownloadStatus
import dev.letsmoe.drift.core.model.StorageUsage
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.downloads.DownloadsState
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.LocalBottomOverlayPadding
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.components.ConfirmDialog
import dev.letsmoe.drift.ui.components.DetailTopBar
import dev.letsmoe.drift.ui.components.PlayShuffleButtons
import dev.letsmoe.drift.ui.components.TrackRow
import dev.letsmoe.drift.ui.formatSongCount
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.navigation.openAlbum
import dev.letsmoe.drift.ui.navigation.openLikedSongs
import dev.letsmoe.drift.ui.navigation.openLocalPlaylist
import dev.letsmoe.drift.ui.navigation.openPlaylist
import dev.letsmoe.drift.ui.navigation.openSettings
import dev.letsmoe.drift.ui.navigation.openSmartPlaylist
import dev.letsmoe.drift.ui.showToastOnFailure
import dev.letsmoe.drift.ui.theme.DriftTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val DOWNLOADS_CONTEXT = "downloads"
private const val SMART_MARK_ALPHA = 0.75f
private const val REVEAL_MS = 320

/** The storage picture, the running queue, the collections kept downloaded and the songs that play offline. */
@Composable
fun DownloadsScreen(modifier: Modifier = Modifier) {
    val downloads = LocalAppContainer.current.downloadsState
    val navController = LocalNavController.current

    DisposableEffect(downloads) {
        downloads.startWatchingLists()
        onDispose { downloads.stopWatchingLists() }
    }

    Column(modifier = modifier.fillMaxSize()) {
        DetailTopBar(
            title = "Downloads",
            onBack = { navController.popBackStack() },
            actions = { DownloadsMenu(downloads = downloads) },
        )
        DownloadsList(downloads = downloads, navController = navController)
    }
}

/** The top bar's overflow menu; deleting everything asks first. */
@Composable
private fun DownloadsMenu(downloads: DownloadsState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val usage by downloads.usage.collectAsStateWithLifecycle()
    val queue by downloads.queue.collectAsStateWithLifecycle()
    var isOpen by remember { mutableStateOf(false) }
    var confirmingDeleteAll by remember { mutableStateOf(false) }

    IconButton(onClick = { isOpen = true }) {
        Icon(DriftIcons.More.outline, contentDescription = "More")
    }
    DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
        DropdownMenuItem(
            text = { Text("Delete all downloads", color = MaterialTheme.colorScheme.error) },
            leadingIcon = {
                Icon(DriftIcons.Delete.outline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            },
            enabled = usage.count > 0 || queue.isNotEmpty(),
            onClick = {
                isOpen = false
                confirmingDeleteAll = true
            },
        )
    }
    if (confirmingDeleteAll) {
        ConfirmDialog(
            title = "Delete all downloads",
            message = "Delete every downloaded song from this device? Your library and playlists are not affected.",
            confirmLabel = "Delete all",
            onConfirm = {
                confirmingDeleteAll = false
                scope.launch { showToastOnFailure(context) { downloads.deleteAll() } }
            },
            onDismiss = { confirmingDeleteAll = false },
        )
    }
}

@Composable
private fun DownloadsList(downloads: DownloadsState, navController: NavController) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tracks by downloads.downloadedTracks.collectAsStateWithLifecycle()
    val queue by downloads.queue.collectAsStateWithLifecycle()
    val collections by downloads.collections.collectAsStateWithLifecycle()
    val statuses by downloads.statuses.collectAsStateWithLifecycle()
    val summary by downloads.summary.collectAsStateWithLifecycle()
    val usage by downloads.usage.collectAsStateWithLifecycle()
    val smartStatus by downloads.smartStatus.collectAsStateWithLifecycle()
    val smartVideoIds by downloads.smartVideoIds.collectAsStateWithLifecycle()
    val errorMessage by downloads.errorMessage.collectAsStateWithLifecycle()
    val shownQueue = rememberShownQueue(queue)
    val coverSources = rememberCoverSources(tracks)
    val breakdown = rememberBreakdown(usage, smartStatus, smartVideoIds, tracks, collections)
    val isEmpty = usage.count == 0 && collections.isEmpty() && queue.isEmpty()

    LazyColumn(contentPadding = PaddingValues(bottom = LocalBottomOverlayPadding.current)) {
        if (isEmpty) {
            item(key = "empty") {
                DownloadsEmptyState(
                    smartIsOn = smartStatus.enabled,
                    onOpenSettings = { navController.openSettings() },
                )
            }
            return@LazyColumn
        }
        item(key = "header") {
            StorageHeaderCard(
                breakdown = breakdown,
                summary = summary,
                onTogglePause = {
                    scope.launch { showToastOnFailure(context) { togglePause(downloads, summary.paused) } }
                },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        item(key = "error") { ErrorNotice(errorMessage = errorMessage) }
        item(key = "active") {
            ActiveSection(
                shownQueue = shownQueue,
                statuses = statuses,
                onCancel = { videoId -> scope.launch { showToastOnFailure(context) { downloads.cancel(videoId) } } },
                onRetry = { videoId -> scope.launch { showToastOnFailure(context) { downloads.retry(videoId) } } },
            )
        }
        collectionsSection(
            collections = collections,
            sources = coverSources,
            smartStatus = smartStatus,
            onOpen = { collection -> openCollection(navController, collection) },
        )
        songsSection(
            tracks = tracks,
            smartVideoIds = smartVideoIds,
            onPlay = { container.playerController.playContext(tracks, DOWNLOADS_CONTEXT) },
            onShuffle = { container.playerController.shuffleContext(tracks, DOWNLOADS_CONTEXT) },
        )
    }
}

/** The queue as the screen shows it: finished downloads stay in place until their exit animation is done. */
@Composable
private fun rememberShownQueue(queue: List<DownloadItem>): List<RetainedQueueItem> {
    var shown by remember { mutableStateOf<List<RetainedQueueItem>>(emptyList()) }
    LaunchedEffect(queue) {
        shown = retainQueue(shown, queue)
        if (shown.any { retained -> retained.isLeaving }) {
            delay(QUEUE_EXIT_MILLIS)
            shown = dropLeaving(shown)
        }
    }
    return shown
}

@Composable
private fun rememberCoverSources(tracks: List<Track>): CoverSources {
    val libraryState = LocalAppContainer.current.libraryState
    val savedItems by libraryState.savedItems.collectAsStateWithLifecycle()
    val playlists by libraryState.playlists.collectAsStateWithLifecycle()
    val smartPlaylists by libraryState.smartPlaylists.collectAsStateWithLifecycle()
    val membership by libraryState.membership.collectAsStateWithLifecycle()
    val likedVideoIds by libraryState.likedVideoIds.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { libraryState.preloadMembership() }

    return remember(tracks, savedItems, playlists, smartPlaylists, membership, likedVideoIds) {
        CoverSources(
            downloadedTracks = tracks,
            likedVideoIds = likedVideoIds,
            savedItems = savedItems.map { saved -> saved.item },
            membership = membership,
            localPlaylists = playlists,
            smartPlaylists = smartPlaylists,
        )
    }
}

@Composable
private fun rememberBreakdown(
    usage: StorageUsage,
    smartStatus: SmartDownloadStatus,
    smartVideoIds: Set<String>,
    tracks: List<Track>,
    collections: List<DownloadCollection>,
): StorageBreakdown {
    return remember(usage, smartStatus, smartVideoIds, tracks, collections) {
        val smartSongCount = tracks.count { track -> track.videoId in smartVideoIds }
        storageBreakdown(usage, smartStatus, smartSongCount, collections)
    }
}

private suspend fun togglePause(downloads: DownloadsState, isPaused: Boolean) {
    if (isPaused) {
        downloads.resume()
        return
    }
    downloads.pause()
}

@Composable
private fun ErrorNotice(errorMessage: String) {
    AnimatedVisibility(
        visible = errorMessage.isNotEmpty(),
        enter = expandVertically(tween(REVEAL_MS, easing = EmphasizedEasing)) + fadeIn(tween(200)),
        exit = shrinkVertically(tween(REVEAL_MS, easing = EmphasizedEasing)) + fadeOut(tween(200)),
    ) {
        Text(
            text = errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun ActiveSection(
    shownQueue: List<RetainedQueueItem>,
    statuses: Map<String, DownloadStatus>,
    onCancel: (String) -> Unit,
    onRetry: (String) -> Unit,
) {
    AnimatedVisibility(
        visible = shownQueue.isNotEmpty(),
        enter = expandVertically(tween(REVEAL_MS, easing = EmphasizedEasing)) + fadeIn(tween(240)),
        exit = shrinkVertically(tween(REVEAL_MS, easing = EmphasizedEasing)) + fadeOut(tween(200)),
    ) {
        ActiveDownloadsCard(
            shown = shownQueue,
            statusOf = { retained -> liveStatus(retained, statuses) },
            onCancel = onCancel,
            onRetry = onRetry,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

// The live status from the core's updates is fresher than the item loaded with the list.
private fun liveStatus(retained: RetainedQueueItem, statuses: Map<String, DownloadStatus>): DownloadStatus {
    val live = statuses[retained.item.track.videoId]
    if (live == null) {
        return retained.item.status
    }
    return live
}

private fun LazyListScope.collectionsSection(
    collections: List<DownloadCollection>,
    sources: CoverSources,
    smartStatus: SmartDownloadStatus,
    onOpen: (DownloadCollection) -> Unit,
) {
    if (collections.isEmpty()) {
        return
    }
    item(key = "collections-title") { SectionTitle(title = "Collections", detail = "${collections.size}") }
    item(key = "collections-row") {
        DownloadCollectionsRow(
            collections = collections,
            sources = sources,
            smartStatus = smartStatus,
            onOpen = onOpen,
        )
    }
}

private fun openCollection(navController: NavController, collection: DownloadCollection) {
    when (collection.kind) {
        CollectionKind.Album -> navController.openAlbum(collection.id)
        CollectionKind.Playlist -> navController.openPlaylist(collection.id)
        CollectionKind.LocalPlaylist -> navController.openLocalPlaylist(collection.id)
        CollectionKind.Likes -> navController.openLikedSongs()
        CollectionKind.Smart -> navController.openSettings()
        CollectionKind.SmartPlaylist -> navController.openSmartPlaylist(collection.id)
    }
}

private fun LazyListScope.songsSection(
    tracks: List<Track>,
    smartVideoIds: Set<String>,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
) {
    if (tracks.isEmpty()) {
        return
    }
    item(key = "songs-title") { SectionTitle(title = "Downloaded songs", detail = formatSongCount(tracks.size)) }
    item(key = "songs-buttons") { PlayShuffleButtons(onPlay = onPlay, onShuffle = onShuffle) }
    itemsIndexed(tracks, key = { _, track -> "song-${track.videoId}" }) { index, track ->
        DownloadedTrackRow(
            track = track,
            tracks = tracks,
            index = index,
            isSmart = track.videoId in smartVideoIds,
            modifier = Modifier.animateItem(),
        )
    }
}

@Composable
private fun DownloadedTrackRow(track: Track, tracks: List<Track>, index: Int, isSmart: Boolean, modifier: Modifier) {
    val playerController = LocalAppContainer.current.playerController
    TrackRow(
        track = track,
        onClick = { playerController.playOrToggle(track, tracks, index, DOWNLOADS_CONTEXT) },
        modifier = modifier,
        trailing = { SmartMark(visible = isSmart) },
    )
}

/** A small sparkle for songs the smart downloads keep; quieter than a badge, it grows in when it applies. */
@Composable
private fun SmartMark(visible: Boolean) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(240)) + scaleIn(tween(240, easing = EmphasizedEasing), initialScale = 0.7f),
        exit = fadeOut(tween(240)) + scaleOut(tween(240, easing = EmphasizedEasing), targetScale = 0.7f),
    ) {
        Icon(
            imageVector = DriftIcons.Sparkle.filled,
            contentDescription = "Kept by smart downloads",
            tint = MaterialTheme.colorScheme.primary.copy(alpha = SMART_MARK_ALPHA),
            modifier = Modifier.padding(horizontal = 4.dp).size(14.dp),
        )
    }
}

@Composable
private fun SectionTitle(title: String, detail: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 10.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        Text(text = detail, style = MaterialTheme.typography.bodySmall, color = DriftTheme.colors.textDim)
    }
}
