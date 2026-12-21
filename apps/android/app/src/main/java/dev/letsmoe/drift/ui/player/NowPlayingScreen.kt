package dev.letsmoe.drift.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.background
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalWindowInfo
import kotlin.coroutines.cancellation.CancellationException
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.Artist
import dev.letsmoe.drift.core.model.QueueEntry
import dev.letsmoe.drift.core.model.bestFor
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.components.AddToPlaylistButton
import dev.letsmoe.drift.ui.components.CoverFill
import dev.letsmoe.drift.ui.components.DataSaverButton
import dev.letsmoe.drift.ui.components.LikeButton
import dev.letsmoe.drift.ui.components.TrackActionSheet
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.openAlbum
import dev.letsmoe.drift.ui.navigation.openArtist
import dev.letsmoe.drift.ui.navigation.openRabbitHole
import dev.letsmoe.drift.ui.navigation.openSearchForJam
import dev.letsmoe.drift.ui.player.lyrics.NowPlayingStage
import dev.letsmoe.drift.ui.theme.Canvas
import dev.letsmoe.drift.ui.theme.DriftTheme
import kotlinx.coroutines.launch

private const val DISMISS_DISTANCE_FRACTION = 0.25f
private const val DISMISS_VELOCITY = 1800f
private const val BACK_FINISH_MS = 220
private val PlayerCornerRadius = 28.dp

/**
 * Slides the Now Playing screen up from the bottom while [isOpen]; its cover is shared with the
 * mini player. The predictive back gesture slides it out to the right, revealing the app below.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun NowPlayingOverlay(isOpen: Boolean, sharedTransitionScope: SharedTransitionScope, onClose: () -> Unit) {
    val backProgress = remember { Animatable(0f) }
    LaunchedEffect(isOpen) {
        if (isOpen) {
            backProgress.snapTo(0f)
        }
    }
    PredictiveBackHandler(enabled = isOpen) { progressEvents ->
        try {
            progressEvents.collect { event -> backProgress.snapTo(event.progress) }
            if (backProgress.value > 0f) {
                backProgress.animateTo(1f, tween(BACK_FINISH_MS, easing = EmphasizedEasing))
            }
            onClose()
        } catch (cancellation: CancellationException) {
            backProgress.animateTo(0f)
            throw cancellation
        }
    }
    AnimatedVisibility(
        visible = isOpen,
        enter = slideInVertically { fullHeight -> fullHeight },
        exit = slideOutVertically { fullHeight -> fullHeight },
    ) {
        val sharedCover = rememberSharedCoverModifier(sharedTransitionScope, this)
        NowPlayingScreen(
            onClose = onClose,
            sharedCover = sharedCover,
            modifier = Modifier.graphicsLayer {
                translationX = size.width * backProgress.value
            },
        )
    }
}

/** How Now Playing is shown: over the whole app on a phone, or as a side panel on a wide window. */
enum class NowPlayingPresentation { Overlay, Panel }

/**
 * The player: gradient from the cover color, big cover, title, seek bar, transport controls,
 * autoplay and queue. As an overlay, dragging down follows the finger and dismisses on distance or
 * fling, and opening an artist or album closes it. As a panel it stays put; [onClose] collapses it.
 */
@Suppress("ModifierParameter")
@Composable
fun NowPlayingScreen(
    onClose: () -> Unit,
    sharedCover: Modifier,
    modifier: Modifier = Modifier,
    presentation: NowPlayingPresentation = NowPlayingPresentation.Overlay,
) {
    val player = LocalAppContainer.current.playerController
    val playContext by player.playContext.collectAsStateWithLifecycle()
    val currentEntry by player.currentEntry.collectAsStateWithLifecycle()
    val navController = LocalNavController.current
    val entry = currentEntry
    if (entry == null) {
        return
    }
    val dismissOffset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val screenHeightPixels = LocalWindowInfo.current.containerSize.height.toFloat()
    val coverColor by rememberCoverColor(entry.track.thumbnails.bestFor(128)?.url)
    var showQueue by remember { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    val isPanel = presentation == NowPlayingPresentation.Panel
    // Leaving for another page closes the overlay; the panel stays beside that page.
    val onLeave: () -> Unit = if (isPanel) ({}) else onClose

    var surface = modifier
        .graphicsLayer {
            translationY = dismissOffset.value
            shape = playerShape(isPanel)
            clip = true
        }
        .fillMaxSize()
        .drawBehind {
            drawRect(Brush.verticalGradient(listOf(coverColor, Canvas), endY = size.height * 0.75f))
            drawRect(Canvas.copy(alpha = 0.35f))
        }
    if (!isPanel) {
        surface = surface.draggable(
            orientation = Orientation.Vertical,
            state = rememberDraggableState { delta ->
                scope.launch { dismissOffset.snapTo((dismissOffset.value + delta).coerceAtLeast(0f)) }
            },
            onDragStopped = { velocity ->
                scope.launch { settleDismissDrag(dismissOffset, velocity, screenHeightPixels, onClose) }
            },
        )
    }

    val playerContent: @Composable ColumnScope.() -> Unit = {
        NowPlayingTopBar(
            playContext = playContext,
            isPanel = isPanel,
            onClose = onClose,
            onMore = { showMore = true },
        )
        NowPlayingStage(
            track = entry.track,
            isLyricsOpen = showLyrics,
            tint = { coverColor },
            modifier = Modifier.weight(1f),
        ) {
            NowPlayingCover(
                entry = entry,
                sharedCover = sharedCover,
                canOpenLyrics = !showLyrics,
                onOpenLyrics = { showLyrics = true },
            )
        }
        TrackInfoRow(entry = entry, onLeave = onLeave)
        Spacer(Modifier.height(8.dp))
        SeekBar()
        Spacer(Modifier.height(8.dp))
        TransportControls()
        Spacer(Modifier.height(12.dp))
        NowPlayingBottomRow(
            track = entry.track,
            isLyricsOpen = showLyrics,
            onToggleLyrics = { showLyrics = !showLyrics },
            onOpenQueue = { showQueue = true },
            onClosePlayer = onLeave,
        )
        Spacer(Modifier.height(8.dp))
    }

    val onAddSongs = {
        showQueue = false
        onLeave()
        navController.openSearchForJam()
    }

    BoxWithConstraints(modifier = surface) {
        if (isPanel && showQueue) {
            BackHandler { showQueue = false }
            QueueContent(
                onDismiss = { showQueue = false },
                onAddSongs = onAddSongs,
                onBack = { showQueue = false },
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(top = 8.dp),
            )
        } else if (isPanel) {
            // The player fills the panel's first screen; the cards follow when it is scrolled.
            val playerHeight = maxHeight
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp),
            ) {
                Column(modifier = Modifier.height(playerHeight), content = playerContent)
                PlayerPanelCards(track = entry.track, coverColor = coverColor, onOpenQueue = { showQueue = true })
                Spacer(Modifier.height(24.dp))
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp),
                content = playerContent,
            )
        }
    }

    if (showQueue && !isPanel) {
        QueueSheet(onDismiss = { showQueue = false }, onAddSongs = onAddSongs)
    }
    if (showMore) {
        MoreSheet(entry = entry, onDismiss = { showMore = false }, onLeave = onLeave)
    }
}

private val PanelCornerRadius = 24.dp

private fun playerShape(isPanel: Boolean): RoundedCornerShape {
    if (isPanel) {
        return RoundedCornerShape(PanelCornerRadius)
    }
    return RoundedCornerShape(topStart = PlayerCornerRadius, topEnd = PlayerCornerRadius)
}

// Closing keeps the dragged offset so the exit slide continues from where the finger left off.
private suspend fun settleDismissDrag(
    dismissOffset: Animatable<Float, *>,
    velocity: Float,
    screenHeightPixels: Float,
    onClose: () -> Unit,
) {
    val isFarEnough = dismissOffset.value > screenHeightPixels * DISMISS_DISTANCE_FRACTION
    if (isFarEnough || velocity > DISMISS_VELOCITY) {
        onClose()
        return
    }
    dismissOffset.animateTo(0f, spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium), velocity)
}

@Composable
private fun MoreSheet(entry: QueueEntry, onDismiss: () -> Unit, onLeave: () -> Unit) {
    val navController = LocalNavController.current
    TrackActionSheet(
        track = entry.track,
        kind = entry.kind,
        onDismiss = onDismiss,
        onOpenAlbum = { album ->
            onLeave()
            navController.openAlbum(album.id)
        },
        onOpenArtist = { artist ->
            onLeave()
            navController.openArtist(artist.id)
        },
        onOpenRabbitHole = { artist ->
            onLeave()
            navController.openRabbitHole(artist.id)
        },
    )
}

@Composable
private fun NowPlayingTopBar(playContext: String, isPanel: Boolean, onClose: () -> Unit, onMore: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CloseButton(isPanel = isPanel, onClose = onClose)
        // Balances the data saver button on the right, so the title stays centred.
        Spacer(Modifier.size(48.dp))
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "PLAYING FROM",
                style = MaterialTheme.typography.labelSmall,
                color = DriftTheme.colors.textMuted,
                letterSpacing = 1.2.sp,
            )
            Text(
                text = contextLabel(playContext),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DataSaverButton()
        IconButton(onClick = onMore) {
            Icon(DriftIcons.More.outline, contentDescription = "More")
        }
    }
}

@Composable
private fun CloseButton(isPanel: Boolean, onClose: () -> Unit) {
    IconButton(onClick = onClose) {
        if (isPanel) {
            Icon(DriftIcons.SidePanel.outline, contentDescription = "Hide player panel")
            return@IconButton
        }
        Icon(DriftIcons.ChevronDown.outline, contentDescription = "Close player")
    }
}

@Suppress("ModifierParameter")
@Composable
private fun NowPlayingCover(
    entry: QueueEntry,
    sharedCover: Modifier,
    canOpenLyrics: Boolean,
    onOpenLyrics: () -> Unit,
) {
    val player = LocalAppContainer.current.playerController
    val isPlaying by player.isPlaying.collectAsStateWithLifecycle()
    // Apple Music feel: the cover shrinks while paused.
    val coverScale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.86f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessLow),
        label = "coverScale",
    )
    CoverFill(
        thumbnails = entry.track.thumbnails,
        requestSize = 400.dp,
        shape = RoundedCornerShape(14.dp),
        modifier = sharedCover
            .fillMaxWidth()
            .aspectRatio(1f)
            .graphicsLayer {
                scaleX = coverScale
                scaleY = coverScale
            }
            .shadow(28.dp, RoundedCornerShape(14.dp), ambientColor = Color.Black, spotColor = Color.Black)
            .clickable(
                enabled = canOpenLyrics,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = "Show lyrics",
                onClick = onOpenLyrics,
            ),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackInfoRow(entry: QueueEntry, onLeave: () -> Unit) {
    val navController = LocalNavController.current

    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.track.title,
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 1,
                modifier = Modifier.basicMarquee(),
            )
            ArtistLinks(
                artists = entry.track.artists,
                onOpenArtist = { artist ->
                    onLeave()
                    navController.openArtist(artist.id)
                },
            )
        }
        AddToPlaylistButton(track = entry.track)
        LikeButton(track = entry.track, kind = entry.kind)
    }
}

@Composable
private fun ArtistLinks(artists: List<Artist>, onOpenArtist: (Artist) -> Unit) {
    Row {
        artists.forEachIndexed { artistIndex, artist ->
            val separator = if (artistIndex < artists.lastIndex) ", " else ""
            val canOpen = artist.id.isNotEmpty()
            Text(
                text = artist.name + separator,
                style = MaterialTheme.typography.bodyLarge,
                color = DriftTheme.colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable(enabled = canOpen) { onOpenArtist(artist) },
            )
        }
    }
}
