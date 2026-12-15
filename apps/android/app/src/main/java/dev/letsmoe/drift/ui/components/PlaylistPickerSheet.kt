package dev.letsmoe.drift.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.PlaylistSummary
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.library.LibraryState
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.LocalSnackbarHostState
import dev.letsmoe.drift.ui.describeError
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.theme.DriftTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Long enough to see the check land before the sheet slides away.
private const val CHECK_PREVIEW_MS = 320L
private const val ROW_STAGGER_MS = 28L
private const val MAX_STAGGERED_ROWS = 8
private val CheckSize = 26.dp

/**
 * Lists the user's playlists with a check on those that already hold [tracks], plus "New playlist".
 * One tap adds the song (or, for a single song that is already there, takes it out again), the
 * sheet closes and a snackbar offers Undo. Several tracks are only ever added.
 */
@Composable
fun PlaylistPickerSheet(tracks: List<Track>, onDismiss: () -> Unit) {
    val library = LocalAppContainer.current.libraryState
    val playlists by library.playlists.collectAsStateWithLifecycle()
    val membership by library.membership.collectAsStateWithLifecycle()
    val snackbars = LocalSnackbarHostState.current
    // Outlives the sheet, which closes right after the tap.
    val applicationScope = LocalAppContainer.current.applicationScope
    val uiScope = rememberCoroutineScope()
    var showNewPlaylistDialog by remember { mutableStateOf(false) }
    val videoIds = tracks.map { track -> track.videoId }
    LaunchedEffect(Unit) { library.preloadMembership() }

    FloatingSheet(onDismiss = onDismiss) { dismiss ->
        PickerHeader(tracks = tracks)
        SheetDivider()
        ActionRow(DriftIcons.Add, "New playlist", { showNewPlaylistDialog = true })
        LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
            itemsIndexed(playlists, key = { _, playlist -> playlist.id }) { index, playlist ->
                PlaylistPickerRow(
                    playlist = playlist,
                    isMember = membership.containsAll(playlist.id, videoIds),
                    appearIndex = index,
                    onClick = {
                        applicationScope.launch { togglePlaylist(library, snackbars, playlist, tracks) }
                        uiScope.launch {
                            delay(CHECK_PREVIEW_MS)
                            dismiss()
                        }
                    },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }

    if (showNewPlaylistDialog) {
        NewPlaylistDialog(
            onDismiss = { showNewPlaylistDialog = false },
            onCreate = { name ->
                showNewPlaylistDialog = false
                applicationScope.launch { createAndAdd(library, snackbars, name, tracks) }
                onDismiss()
            },
        )
    }
}

@Composable
private fun PickerHeader(tracks: List<Track>) {
    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(text = "Save to playlist", style = MaterialTheme.typography.titleSmall)
        val subtitle = pickerSubtitle(tracks)
        if (subtitle.isNotEmpty()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = DriftTheme.colors.textDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun pickerSubtitle(tracks: List<Track>): String {
    if (tracks.size == 1) {
        return tracks.first().title
    }
    return "${tracks.size} songs"
}

@Composable
private fun PlaylistPickerRow(
    playlist: PlaylistSummary,
    isMember: Boolean,
    appearIndex: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rowColor by animateColorAsState(
        targetValue = if (isMember) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent,
        animationSpec = tween(220),
        label = "pickerRowColor",
    )
    val appear = rememberAppearProgress(appearIndex)
    Row(
        modifier = modifier
            .graphicsLayer {
                alpha = appear.value
                translationY = (1f - appear.value) * 24.dp.toPx()
            }
            .padding(horizontal = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(rowColor)
            .pressScaleClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Cover(playlist.thumbnails, size = 44.dp, shape = RoundedCornerShape(6.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(playlist.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = "${playlist.trackCount} songs",
                style = MaterialTheme.typography.bodySmall,
                color = DriftTheme.colors.textDim,
            )
        }
        MembershipMark(isMember = isMember)
    }
}

/** Rows rise and fade in one after another the first time the list shows. */
@Composable
internal fun rememberAppearProgress(index: Int): Animatable<Float, *> {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index.coerceAtMost(MAX_STAGGERED_ROWS) * ROW_STAGGER_MS)
        progress.animateTo(1f, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow))
    }
    return progress
}

/** An empty ring that fills with the accent and pops a check when the playlist holds the song. */
@Composable
private fun MembershipMark(isMember: Boolean) {
    val fill by animateColorAsState(
        targetValue = if (isMember) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = tween(220),
        label = "markFill",
    )
    val ring by animateColorAsState(
        targetValue = if (isMember) MaterialTheme.colorScheme.primary else DriftTheme.colors.borderStrong,
        animationSpec = tween(220),
        label = "markRing",
    )
    Box(
        modifier = Modifier
            .size(CheckSize)
            .clip(CircleShape)
            .background(fill)
            .border(width = 1.5.dp, color = ring, shape = CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedVisibility(
            visible = isMember,
            enter = scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium), initialScale = 0.3f) +
                fadeIn(tween(90)),
            exit = scaleOut(tween(90), targetScale = 0.3f) + fadeOut(tween(90)),
        ) {
            Icon(
                imageVector = DriftIcons.Check.outline,
                contentDescription = "Already in this playlist",
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

private suspend fun togglePlaylist(
    library: LibraryState,
    snackbars: SnackbarHostState,
    playlist: PlaylistSummary,
    tracks: List<Track>,
) {
    val isRemoval = tracks.size == 1 && library.membership.value.contains(playlist.id, tracks.first().videoId)
    try {
        if (isRemoval) {
            removeWithUndo(library, snackbars, playlist, tracks)
            return
        }
        addWithUndo(library, snackbars, playlist, tracks)
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        snackbars.showMessage(describeError(error))
    }
}

private suspend fun addWithUndo(
    library: LibraryState,
    snackbars: SnackbarHostState,
    playlist: PlaylistSummary,
    tracks: List<Track>,
) {
    val added = library.addMissingTracks(playlist.id, tracks)
    if (added.isEmpty()) {
        snackbars.showMessage("Already in ${playlist.name}")
        return
    }
    snackbars.showWithUndo("Added to ${playlist.name}") { library.removeTracks(playlist.id, added) }
}

private suspend fun removeWithUndo(
    library: LibraryState,
    snackbars: SnackbarHostState,
    playlist: PlaylistSummary,
    tracks: List<Track>,
) {
    val removed = library.removeTracks(playlist.id, tracks)
    snackbars.showWithUndo("Removed from ${playlist.name}") { library.restoreTracks(playlist.id, removed) }
}

private suspend fun createAndAdd(library: LibraryState, snackbars: SnackbarHostState, name: String, tracks: List<Track>) {
    try {
        val created = library.createPlaylist(name)
        val added = library.addMissingTracks(created.id, tracks)
        snackbars.showWithUndo("Added to $name") { library.removeTracks(created.id, added) }
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        snackbars.showMessage(describeError(error))
    }
}
