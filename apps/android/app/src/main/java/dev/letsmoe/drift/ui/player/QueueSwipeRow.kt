package dev.letsmoe.drift.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import dev.letsmoe.drift.ui.icons.DriftIcon
import dev.letsmoe.drift.ui.icons.DriftIcons
import kotlin.math.abs
import kotlin.math.min
import kotlinx.coroutines.launch

// How far, relative to the row width, a swipe has to travel before releasing it commits.
private const val COMMIT_FRACTION = 0.35f
private const val BADGE_MIN_SCALE = 0.5f
private const val BADGE_POP_SCALE = 1.25f
private const val UNCOMMITTED_ALPHA = 0.55f
private const val SLIDE_OUT_MS = 180
private const val SETTLED = 0f

/**
 * A row that is swiped left to remove and right to play next, when [canRemove] and [canPlayNext]
 * allow it. A coloured background with an icon shows what releasing does: the icon grows with the
 * swipe, pops and ticks once the commit distance is passed. A removal slides the row out before
 * [onRemove] is called; play next springs the row back, as the list moves the entry into place.
 */
@Composable
fun SwipeActionRow(
    canRemove: Boolean,
    canPlayNext: Boolean,
    onRemove: () -> Unit,
    onPlayNext: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val offset = remember { Animatable(SETTLED) }
    var widthPx by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val commitDistance = widthPx * COMMIT_FRACTION
    val isPastCommit by remember {
        derivedStateOf { commitDistance > 0f && abs(offset.value) >= commitDistance }
    }
    val direction by remember { derivedStateOf { swipeDirection(offset.value) } }

    LaunchedEffect(isPastCommit) {
        if (isPastCommit) {
            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
        }
    }

    val draggableState = rememberDraggableState { delta ->
        val reachable = offset.value + delta
        val allowed = reachable.coerceIn(minimumOffset(canRemove, widthPx), maximumOffset(canPlayNext, widthPx))
        scope.launch { offset.snapTo(allowed) }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { size -> widthPx = size.width.toFloat() }
            .draggable(
                state = draggableState,
                orientation = Orientation.Horizontal,
                enabled = canRemove || canPlayNext,
                onDragStopped = {
                    scope.launch {
                        settle(offset, widthPx, commitDistance, onRemove, onPlayNext)
                    }
                },
            ),
    ) {
        if (direction != 0) {
            SwipeBackground(
                direction = direction,
                offset = { offset.value },
                commitDistance = commitDistance,
                isPastCommit = isPastCommit,
                modifier = Modifier.matchParentSize(),
            )
        }
        Box(modifier = Modifier.graphicsLayer { translationX = offset.value }) {
            content()
        }
    }
}

private fun swipeDirection(offset: Float): Int {
    if (offset < 0f) {
        return -1
    }
    if (offset > 0f) {
        return 1
    }
    return 0
}

private fun minimumOffset(canRemove: Boolean, widthPx: Float): Float {
    if (canRemove) {
        return -widthPx
    }
    return SETTLED
}

private fun maximumOffset(canPlayNext: Boolean, widthPx: Float): Float {
    if (canPlayNext) {
        return widthPx
    }
    return SETTLED
}

private suspend fun settle(
    offset: Animatable<Float, *>,
    widthPx: Float,
    commitDistance: Float,
    onRemove: () -> Unit,
    onPlayNext: () -> Unit,
) {
    val released = offset.value
    if (released <= -commitDistance && commitDistance > 0f) {
        offset.animateTo(-widthPx, tween(SLIDE_OUT_MS))
        onRemove()
        return
    }
    if (released >= commitDistance && commitDistance > 0f) {
        onPlayNext()
    }
    offset.animateTo(
        SETTLED,
        spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
    )
}

@Composable
private fun SwipeBackground(
    direction: Int,
    offset: () -> Float,
    commitDistance: Float,
    isPastCommit: Boolean,
    modifier: Modifier = Modifier,
) {
    val isRemove = direction < 0
    val color by animateColorAsState(
        targetValue = backgroundColor(isRemove, isPastCommit),
        label = "swipeBackground",
    )
    val pop by animateFloatAsState(
        targetValue = badgePopScale(isPastCommit),
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "swipeBadgePop",
    )
    Box(
        modifier = modifier
            .background(color)
            .padding(horizontal = 24.dp),
        contentAlignment = badgeAlignment(isRemove),
    ) {
        Icon(
            imageVector = badgeIcon(isRemove).outline,
            contentDescription = badgeDescription(isRemove),
            tint = badgeTint(isRemove),
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer {
                    val progress = min(1f, abs(offset()) / maxOf(commitDistance, 1f))
                    val growth = BADGE_MIN_SCALE + (1f - BADGE_MIN_SCALE) * progress
                    scaleX = growth * pop
                    scaleY = growth * pop
                },
        )
    }
}

// Dimmed until the commit distance is passed, so the colour itself says "now it counts".
@Composable
private fun backgroundColor(isRemove: Boolean, isPastCommit: Boolean): Color {
    var color = MaterialTheme.colorScheme.primary
    if (isRemove) {
        color = MaterialTheme.colorScheme.error
    }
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

@Composable
private fun badgeTint(isRemove: Boolean): Color {
    if (isRemove) {
        return MaterialTheme.colorScheme.onError
    }
    return MaterialTheme.colorScheme.onPrimary
}

private fun badgeAlignment(isRemove: Boolean): Alignment {
    if (isRemove) {
        return Alignment.CenterEnd
    }
    return Alignment.CenterStart
}

private fun badgeIcon(isRemove: Boolean): DriftIcon {
    if (isRemove) {
        return DriftIcons.Delete
    }
    return DriftIcons.AddToPlaylist
}

private fun badgeDescription(isRemove: Boolean): String {
    if (isRemove) {
        return "Remove"
    }
    return "Play next"
}
