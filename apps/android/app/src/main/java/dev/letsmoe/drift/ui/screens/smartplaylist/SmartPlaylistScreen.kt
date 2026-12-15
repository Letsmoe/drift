package dev.letsmoe.drift.ui.screens.smartplaylist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.CollectionKind
import dev.letsmoe.drift.core.model.SmartPlaylistPage
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.appViewModel
import dev.letsmoe.drift.ui.components.CollectionDownloadButton
import dev.letsmoe.drift.ui.components.CollectionMoreButton
import dev.letsmoe.drift.ui.components.ConfirmDialog
import dev.letsmoe.drift.ui.components.CoverMosaic
import dev.letsmoe.drift.ui.components.EnsureRatings
import dev.letsmoe.drift.ui.components.PlayShuffleButtons
import dev.letsmoe.drift.ui.components.SparkleBadge
import dev.letsmoe.drift.ui.components.TrackRow
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.openSmartPlaylistEditor
import dev.letsmoe.drift.ui.screens.detail.DetailActionRow
import dev.letsmoe.drift.ui.screens.detail.DetailHeader
import dev.letsmoe.drift.ui.screens.detail.DetailLoadState
import dev.letsmoe.drift.ui.screens.detail.DetailScaffold
import dev.letsmoe.drift.ui.screens.detail.detailListPadding
import dev.letsmoe.drift.ui.screens.localplaylist.playlistSummary
import dev.letsmoe.drift.ui.showToastOnFailure
import dev.letsmoe.drift.ui.theme.DriftTheme
import kotlinx.coroutines.launch

private val HeaderBadgeSize = 16.dp

/** A smart playlist: its songs as the rules select them now, read-only, with "Edit rules" in place of reordering. */
@Composable
fun SmartPlaylistScreen(playlistId: String, modifier: Modifier = Modifier) {
    val viewModel = appViewModel { container ->
        SmartPlaylistViewModel(container.core, container.libraryState, playlistId)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    DetailLoadState(state = state, onRetry = viewModel::retry, modifier = modifier) { page ->
        SmartPlaylistContent(page = page, viewModel = viewModel, modifier = modifier)
    }
}

@Composable
private fun SmartPlaylistContent(page: SmartPlaylistPage, viewModel: SmartPlaylistViewModel, modifier: Modifier) {
    val navController = LocalNavController.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var isConfirmingDelete by remember { mutableStateOf(false) }
    EnsureRatings(page.tracks)

    DetailScaffold(title = page.name, listState = listState, modifier = modifier) {
        SmartPlaylistList(
            page = page,
            listState = listState,
            onEditRules = { navController.openSmartPlaylistEditor(page.id) },
            onDelete = { isConfirmingDelete = true },
        )
    }

    if (isConfirmingDelete) {
        ConfirmDialog(
            title = "Delete smart playlist",
            message = "Delete \"${page.name}\"? Only its rules go; your songs stay.",
            confirmLabel = "Delete",
            onConfirm = {
                isConfirmingDelete = false
                scope.launch {
                    showToastOnFailure(context) {
                        viewModel.delete()
                        navController.popBackStack()
                    }
                }
            },
            onDismiss = { isConfirmingDelete = false },
        )
    }
}

@Composable
private fun SmartPlaylistList(
    page: SmartPlaylistPage,
    listState: LazyListState,
    onEditRules: () -> Unit,
    onDelete: () -> Unit,
) {
    val playerController = LocalAppContainer.current.playerController
    val playContext = "smartplaylist:${page.id}"
    val tracks = page.tracks
    LazyColumn(state = listState, contentPadding = detailListPadding()) {
        item(key = "header") { SmartPlaylistHeader(page = page) }
        item(key = "actions") {
            DetailActionRow {
                CollectionDownloadButton(kind = CollectionKind.SmartPlaylist, id = page.id, title = page.name)
                IconButton(onClick = onEditRules) {
                    Icon(DriftIcons.Edit.outline, contentDescription = "Edit rules", tint = DriftTheme.colors.textMuted)
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        DriftIcons.Delete.outline,
                        contentDescription = "Delete smart playlist",
                        tint = DriftTheme.colors.textMuted,
                    )
                }
                CollectionMoreButton(title = page.name, tracks = tracks)
            }
        }
        item(key = "playShuffle") {
            PlayShuffleButtons(
                onPlay = { playerController.playContext(tracks, playContext) },
                onShuffle = { playerController.shuffleContext(tracks, playContext) },
            )
        }
        if (tracks.isEmpty()) {
            item(key = "empty") { NothingMatches(onEditRules = onEditRules) }
        }
        items(tracks, key = { track -> track.videoId }) { track ->
            TrackRow(
                track = track,
                onClick = {
                    val index = tracks.indexOfFirst { candidate -> candidate.videoId == track.videoId }
                    playerController.playOrToggle(track, tracks, index.coerceAtLeast(0), playContext)
                },
                modifier = Modifier.animateItem(),
            )
        }
    }
}

@Composable
private fun SmartPlaylistHeader(page: SmartPlaylistPage) {
    val libraryState = LocalAppContainer.current.libraryState
    val playlists by libraryState.playlists.collectAsStateWithLifecycle()
    val playlistNames = playlists.associate { summary -> summary.id to summary.name }
    val coverThumbnails = page.tracks.map { track -> track.thumbnails }.filter { thumbnails -> thumbnails.isNotEmpty() }
    DetailHeader(
        title = page.name,
        thumbnails = coverThumbnails.firstOrNull() ?: emptyList(),
        cover = { CoverMosaic(coverThumbnails = coverThumbnails, size = 240.dp) },
    ) {
        Text(
            text = playlistSummary(page.tracks),
            style = MaterialTheme.typography.bodyMedium,
            color = DriftTheme.colors.textMuted,
        )
        Row(
            modifier = Modifier.padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SparkleBadge(size = HeaderBadgeSize)
            Text(
                text = describeRules(page.rules, playlistNames),
                style = MaterialTheme.typography.bodySmall,
                color = DriftTheme.colors.textDim,
            )
        }
    }
}

@Composable
private fun NothingMatches(onEditRules: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "No songs match these rules yet. It fills up as you play and like songs.",
            style = MaterialTheme.typography.bodyMedium,
            color = DriftTheme.colors.textDim,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 16.dp),
        )
        Button(onClick = onEditRules) { Text("Edit rules") }
    }
}
