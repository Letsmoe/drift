package dev.letsmoe.drift.ui.player

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.QueueEntry
import dev.letsmoe.drift.core.model.QueueState
import dev.letsmoe.drift.core.model.RepeatMode
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.player.PlayerController
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.components.AddedByAvatar
import dev.letsmoe.drift.ui.components.Cover
import dev.letsmoe.drift.ui.components.HiddenMark
import dev.letsmoe.drift.ui.components.UnavailableMark
import dev.letsmoe.drift.ui.components.dimmed
import dev.letsmoe.drift.ui.components.PlayingIndicator
import dev.letsmoe.drift.ui.components.SteerSheet
import dev.letsmoe.drift.ui.components.TrackActionSheet
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.theme.DriftTheme
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyListState
import sh.calvin.reorderable.rememberReorderableLazyListState

private const val LIFTED_SCALE_GAIN = 0.03f
private val LiftedElevation = 12.dp
private val RowShape = RoundedCornerShape(12.dp)
// Room for the footer, so the undo snackbar sits above it.
private val FooterHeight = 56.dp

/**
 * The play queue: the current entry in accent, then "Next up" and the autoplay entries; shuffle,
 * repeat and autoplay toggles at the bottom. Upcoming entries are swiped left to remove (with an
 * undo) and right to play next, dragged by the handle to reorder, or tapped to jump. Gestures apply
 * to a local copy at once and are sent to the core when they finish. For a party speaker guest it
 * shows the host's queue read-only, with a note instead of the toggles and a way to add songs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(onDismiss: () -> Unit, onAddSongs: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        QueueContent(
            onDismiss = onDismiss,
            onAddSongs = onAddSongs,
            modifier = Modifier.fillMaxHeight(0.92f).navigationBarsPadding(),
        )
    }
}

/**
 * The queue itself, without a sheet around it: the bottom sheet on a phone, the player panel on a
 * wide window. [onDismiss] is called when clearing the queue leaves nothing to show; [onBack], when
 * given, adds a back button to the header.
 */
@Composable
fun QueueContent(
    onDismiss: () -> Unit,
    onAddSongs: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val player = LocalAppContainer.current.playerController
    val queueView by player.queueView.collectAsStateWithLifecycle()
    val queue = queueView.state
    val isReadOnly = queueView.isHostQueue
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // Kept here, not in a row: steering replaces the autoplay entries, rows included.
    var showSteer by remember { mutableStateOf(false) }

    fun offerUndo(removed: Track, queueIndex: Int) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = "Removed ${removed.title}",
                actionLabel = "Undo",
                withDismissAction = true,
            )
            if (result == SnackbarResult.ActionPerformed) {
                player.insertIntoQueue(removed, queueIndex)
            }
        }
    }

    Box(modifier = modifier) {
        Column(modifier = Modifier.fillMaxSize()) {
            QueueHeader(isReadOnly = isReadOnly, onBack = onBack, onClear = {
                player.clearQueue()
                onDismiss()
            })
            QueueList(
                queue = queue,
                player = player,
                isReadOnly = isReadOnly,
                onRemoved = ::offerUndo,
                onSteer = { showSteer = true },
                modifier = Modifier.weight(1f),
            )
            if (isReadOnly) {
                HostQueueFooter(onAddSongs = onAddSongs)
            } else {
                QueueFooter(queue = queue, player = player, onSteer = { showSteer = true })
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = FooterHeight),
        )
    }
    if (showSteer) {
        SteerSheet(onDismiss = { showSteer = false })
    }
}

@Composable
private fun QueueHeader(isReadOnly: Boolean, onBack: (() -> Unit)?, onClear: () -> Unit) {
    var startPadding = 20.dp
    if (onBack != null) {
        startPadding = 4.dp
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = startPadding, end = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(DriftIcons.Back.outline, contentDescription = "Back to the player")
            }
        }
        Text("Queue", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (!isReadOnly) {
            TextButton(onClick = onClear) { Text("Clear queue") }
        }
    }
}

@Composable
private fun QueueList(
    queue: QueueState,
    player: PlayerController,
    isReadOnly: Boolean,
    onRemoved: (Track, Int) -> Unit,
    onSteer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lazyListState = rememberLazyListState()
    val haptics = LocalHapticFeedback.current
    var upcoming by remember { mutableStateOf(queue.upcomingEntries) }
    // Follow the core's queue; gestures have already changed the local copy to match.
    LaunchedEffect(queue.entries, queue.index) {
        upcoming = queue.upcomingEntries
    }
    val reorderableState = rememberReorderableLazyListState(lazyListState) { from, to ->
        val draggedId = from.key as? Long
        val targetId = to.key as? Long
        if (draggedId != null && targetId != null) {
            upcoming = moveEntry(upcoming, draggedId, targetId)
        }
    }
    val nowPlaying = queue.currentEntry
    val startsWithUserEntries = upcoming.firstOrNull()?.autoplay == false

    fun commitDrop(entryId: Long) {
        val queueIndex = queueIndexAfterDrop(upcoming, entryId, queue.index) ?: return
        player.move(entryId, queueIndex)
    }

    fun remove(entry: QueueEntry) {
        val queueIndex = queueIndexAfterDrop(upcoming, entry.id, queue.index) ?: return
        upcoming = withoutEntry(upcoming, entry.id)
        player.remove(entry.id)
        onRemoved(entry.track, queueIndex)
    }

    fun playNext(entry: QueueEntry) {
        upcoming = moveToFront(upcoming, entry.id)
        player.move(entry.id, queue.index + 1)
    }
    if (!isReadOnly) {
        RemoveDismissedAutoplay(queue, player)
    }

    LazyColumn(state = lazyListState, modifier = modifier) {
        if (nowPlaying != null) {
            item(key = "header-now") { QueueSectionTitle("Now playing") }
            item(key = "now-${nowPlaying.id}") { NowPlayingRow(nowPlaying, player) }
        }
        if (startsWithUserEntries) {
            item(key = "header-next") { QueueSectionTitle("Next up") }
        }
        items(upcoming.size, key = { position -> upcoming[position].id }) { position ->
            val entry = upcoming[position]
            ReorderableQueueItem(reorderableState, entry.id) { isDragging ->
                val gestures = gesturesFor(queue.index + 1 + position, queue.index, isReadOnly)
                UpcomingRow(
                    entry = entry,
                    isDragging = isDragging,
                    gestures = gestures,
                    showsAutoplayLabel = startsAutoplaySection(upcoming, position),
                    // Steering shapes the autoplay of this phone's own queue only.
                    onSteer = onSteer.takeUnless { isReadOnly },
                    onJump = { jumpUnlessReadOnly(player, entry, isReadOnly) },
                    onRemove = { remove(entry) },
                    onPlayNext = { playNext(entry) },
                    dragHandle = dragHandle(haptics) { commitDrop(entry.id) },
                )
            }
        }
    }
}

private fun jumpUnlessReadOnly(player: PlayerController, entry: QueueEntry, isReadOnly: Boolean) {
    if (isReadOnly) {
        return
    }
    player.jump(entry.id)
}

@Composable
private fun LazyItemScope.ReorderableQueueItem(
    state: ReorderableLazyListState,
    entryId: Long,
    content: @Composable ReorderableCollectionItemScope.(isDragging: Boolean) -> Unit,
) {
    ReorderableItem(
        state = state,
        key = entryId,
        animateItemModifier = Modifier.animateItem(
            placementSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMedium,
                visibilityThreshold = IntOffset.VisibilityThreshold,
            ),
        ),
        content = content,
    )
}

/** Takes autoplay picks the user said "less like this" about out of the upcoming songs. */
@Composable
private fun RemoveDismissedAutoplay(queue: QueueState, player: PlayerController) {
    val dismissedVideoIds by LocalAppContainer.current.feedbackState.dismissedVideoIds.collectAsStateWithLifecycle()
    LaunchedEffect(dismissedVideoIds, queue.entries, queue.index) {
        val dismissedEntries = queue.upcomingEntries.filter { entry ->
            entry.autoplay && entry.track.videoId in dismissedVideoIds
        }
        for (entry in dismissedEntries) {
            player.remove(entry.id)
        }
    }
}

private fun ReorderableCollectionItemScope.dragHandle(haptics: HapticFeedback, onDropped: () -> Unit): Modifier =
    Modifier.draggableHandle(
        onDragStarted = { haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) },
        onDragStopped = {
            haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
            onDropped()
        },
    )

@Composable
private fun QueueSectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp),
    )
}

/** "Autoplay" with a Steer button that bends what the next picks look like. */
@Composable
private fun AutoplaySectionTitle(onSteer: (() -> Unit)?) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("Autoplay", style = MaterialTheme.typography.titleMedium)
        if (onSteer != null) {
            SteerButton(onSteer)
        }
    }
}

@Composable
private fun SteerButton(onSteer: () -> Unit) {
    val steering by LocalAppContainer.current.steeringState.steering.collectAsStateWithLifecycle()
    TextButton(onClick = onSteer) {
        Icon(
            imageVector = DriftIcons.Steer.select(!steering.isNeutral),
            contentDescription = null,
            modifier = Modifier.padding(end = 6.dp).size(18.dp),
        )
        Text("Steer")
    }
}

@Composable
private fun EntryText(entry: QueueEntry, titleColor: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(entry.track.title, style = MaterialTheme.typography.bodyLarge, color = titleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            text = entry.track.artistNames,
            style = MaterialTheme.typography.bodySmall,
            color = DriftTheme.colors.textDim,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun NowPlayingRow(entry: QueueEntry, player: PlayerController) {
    val isPlaying by player.isPlaying.collectAsStateWithLifecycle()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .background(DriftTheme.colors.accent.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Cover(entry.track.thumbnails, size = 44.dp)
        EntryText(entry, DriftTheme.colors.accent, Modifier.weight(1f))
        AddedByAvatar(entry)
        PlayingIndicator(isPlaying = isPlaying, color = DriftTheme.colors.accent, modifier = Modifier.padding(end = 8.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UpcomingRow(
    entry: QueueEntry,
    isDragging: Boolean,
    gestures: Set<QueueGesture>,
    showsAutoplayLabel: Boolean,
    onSteer: (() -> Unit)?,
    onJump: () -> Unit,
    onRemove: () -> Unit,
    onPlayNext: () -> Unit,
    dragHandle: Modifier,
) {
    val lift by animateFloatAsState(
        targetValue = liftTarget(isDragging),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "queueRowLift",
    )
    val surface = MaterialTheme.colorScheme.surface
    val liftedSurface = DriftTheme.colors.surfaceHover
    val haptics = LocalHapticFeedback.current
    var showActions by remember { mutableStateOf(false) }
    Column {
        if (showsAutoplayLabel) {
            AutoplaySectionTitle(onSteer = onSteer)
        }
        SwipeActionRow(
            canRemove = QueueGesture.Remove in gestures,
            canPlayNext = QueueGesture.PlayNext in gestures,
            onRemove = onRemove,
            onPlayNext = onPlayNext,
            modifier = Modifier.graphicsLayer {
                scaleX = 1f + LIFTED_SCALE_GAIN * lift
                scaleY = 1f + LIFTED_SCALE_GAIN * lift
                shadowElevation = LiftedElevation.toPx() * lift
                shape = RowShape
            },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(lerp(surface, liftedSurface, lift))
                    .dimmed(entry.isSkipped)
                    .combinedClickable(
                        onClick = onJump,
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            showActions = true
                        },
                    )
                    .padding(start = 20.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Cover(entry.track.thumbnails, size = 44.dp)
                EntryText(entry, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                if (entry.hidden) {
                    HiddenMark()
                }
                if (entry.unavailable) {
                    UnavailableMark()
                }
                AddedByAvatar(entry)
                if (QueueGesture.Reorder in gestures) {
                    IconButton(onClick = {}, modifier = dragHandle) {
                        Icon(DriftIcons.DragHandle.outline, contentDescription = "Reorder", tint = DriftTheme.colors.textDim)
                    }
                }
            }
        }
    }
    if (showActions) {
        TrackActionSheet(
            track = entry.track,
            kind = entry.kind,
            onDismiss = { showActions = false },
        )
    }
}

private fun liftTarget(isDragging: Boolean): Float {
    if (isDragging) {
        return 1f
    }
    return 0f
}

/** What replaces the toggles for a party speaker guest: the queue is the host's, but songs can still be added. */
@Composable
private fun HostQueueFooter(onAddSongs: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(DriftTheme.colors.surfaceRaised)
            .padding(start = 24.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "The host controls the queue",
            style = MaterialTheme.typography.bodyMedium,
            color = DriftTheme.colors.textDim,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onAddSongs) { Text("Add songs") }
    }
}

@Composable
private fun QueueFooter(queue: QueueState, player: PlayerController, onSteer: () -> Unit) {
    val accent = DriftTheme.colors.accent
    val idle = MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(DriftTheme.colors.surfaceRaised)
            .padding(horizontal = 24.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = player::toggleShuffle) {
            Icon(DriftIcons.Shuffle.outline, contentDescription = "Shuffle", tint = if (queue.shuffle) accent else idle)
        }
        IconButton(onClick = player::cycleRepeat) {
            val icon = if (queue.repeat == RepeatMode.One) DriftIcons.RepeatOnce else DriftIcons.Repeat
            val tint = if (queue.repeat == RepeatMode.Off) idle else accent
            Icon(icon.outline, contentDescription = "Repeat", tint = tint)
        }
        IconButton(onClick = { player.setAutoplay(!queue.autoplay) }) {
            Icon(DriftIcons.Infinity.outline, contentDescription = "Autoplay", tint = if (queue.autoplay) accent else idle)
        }
        IconButton(onClick = onSteer) {
            Icon(DriftIcons.Steer.outline, contentDescription = "Steer recommendations", tint = idle)
        }
    }
}
