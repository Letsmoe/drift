package dev.letsmoe.drift.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.ui.icons.DriftIcons
import kotlin.math.min
import kotlinx.coroutines.launch

// How far, relative to the row width, a swipe has to travel before releasing it commits.
private const val COMMIT_FRACTION = 0.3f

// The row follows the finger only this far; past it the swipe has said all it can.
private const val MAX_TRAVEL_FRACTION = 0.5f
private const val BADGE_MIN_SCALE = 0.5f
private const val BADGE_POP_SCALE = 1.2f
private const val UNCOMMITTED_ALPHA = 0.55f

/** How far a row may be pulled to the right: only that way, and no further than a part of its width. */
internal fun swipeToSaveOffset(requested: Float, widthPx: Float): Float =
    requested.coerceIn(0f, widthPx * MAX_TRAVEL_FRACTION)

/** True when letting go at [offset] saves the row's song. */
internal fun swipeToSaveCommits(offset: Float, widthPx: Float): Boolean {
    if (widthPx <= 0f) {
        return false
    }
    return offset >= widthPx * COMMIT_FRACTION
}

/**
 * A row that is swiped to the right to save its song to a playlist: a coloured background with the
 * playlist icon and a label shows what releasing does, and ticks once the distance is enough. The
 * row then springs back and [onSave] runs, which opens the playlist picker; letting go early only
 * springs back. It travels no further than half its width, so a long drag never looks like a delete.
 * With [enabled] false the content is shown as it is.
 */
@Composable
fun SwipeToSaveRow(
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        content()
        return
    }
    val offset = remember { Animatable(0f) }
    var widthPx by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val isPastCommit by remember { derivedStateOf { swipeToSaveCommits(offset.value, widthPx) } }

    LaunchedEffect(isPastCommit) {
        if (isPastCommit) {
            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
        }
    }

    val draggableState = rememberDraggableState { delta ->
        scope.launch { offset.snapTo(swipeToSaveOffset(offset.value + delta, widthPx)) }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { size -> widthPx = size.width.toFloat() }
            .draggable(
                state = draggableState,
                orientation = Orientation.Horizontal,
                onDragStopped = {
                    scope.launch {
                        val commits = swipeToSaveCommits(offset.value, widthPx)
                        offset.animateTo(0f, springBack())
                        if (commits) {
                            onSave()
                        }
                    }
                },
            ),
    ) {
        if (offset.value > 0f) {
            SaveBackground(
                offset = { offset.value },
                commitDistance = widthPx * COMMIT_FRACTION,
                isPastCommit = isPastCommit,
                modifier = Modifier.matchParentSize(),
            )
        }
        // Opaque while pulled, so the coloured background does not show through the row.
        Box(
            modifier = Modifier
                .graphicsLayer { translationX = offset.value }
                .background(coveringColor(isPulled = offset.value > 0f)),
        ) {
            content()
        }
    }
}

@Composable
private fun coveringColor(isPulled: Boolean): Color {
    if (isPulled) {
        return MaterialTheme.colorScheme.background
    }
    return Color.Transparent
}

private fun springBack() = spring<Float>(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)

@Composable
private fun SaveBackground(
    offset: () -> Float,
    commitDistance: Float,
    isPastCommit: Boolean,
    modifier: Modifier = Modifier,
) {
    val color by animateColorAsState(
        targetValue = backgroundColor(isPastCommit),
        label = "saveSwipeBackground",
    )
    val pop by animateFloatAsState(
        targetValue = badgePopScale(isPastCommit),
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "saveSwipeBadgePop",
    )
    Row(
        modifier = modifier
            .background(color)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = DriftIcons.AddToPlaylist.outline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer {
                    val progress = min(1f, offset() / maxOf(commitDistance, 1f))
                    val growth = BADGE_MIN_SCALE + (1f - BADGE_MIN_SCALE) * progress
                    scaleX = growth * pop
                    scaleY = growth * pop
                },
        )
        Text(
            text = "Save to playlist",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onPrimary,
            maxLines = 1,
        )
    }
}

// Dimmed until the commit distance is passed, so the colour itself says "now it counts".
@Composable
private fun backgroundColor(isPastCommit: Boolean): Color {
    val color = MaterialTheme.colorScheme.primary
    if (isPastCommit) {
        return color
    }
    return color.copy(alpha = UNCOMMITTED_ALPHA)
}

private fun badgePopScale(isPastCommit: Boolean): Float {
    if (isPastCommit) {
        return BADGE_POP_SCALE
    }
    return 1f
}
