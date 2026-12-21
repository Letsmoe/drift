package dev.letsmoe.drift.ui.player.lyrics

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.LyricLine
import dev.letsmoe.drift.core.model.Lyrics
import dev.letsmoe.drift.lyrics.activeLineIndex
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.components.pressScale
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

private const val FOCUS_FRACTION = 0.3f
private const val RESUME_FOLLOW_DELAY_MS = 4000L
private const val FOLLOW_SCROLL_MS = 520
private const val HIGHLIGHT_MS = 360
private const val INACTIVE_LINE_SCALE = 0.9f
private const val EDGE_FADE_FRACTION = 0.1f
private const val ACTIVE_WHITENESS = 0.94f
private const val UPCOMING_WHITENESS = 0.62f
private const val PAST_WHITENESS = 0.5f
private const val UPCOMING_ALPHA = 0.7f
private const val PAST_ALPHA = 0.4f

private enum class LinePosition { Past, Active, Upcoming }

/**
 * The lines of [lyrics]. Synced lyrics follow the playing position, highlight the current line and
 * seek when a line is tapped; dragging the list pauses following for a few seconds. Plain lyrics
 * are just scrollable text. Pressing and holding any line calls [onShareLine] with its index.
 * Without [followsOnly] synced lyrics can also be dragged; with it they only follow the song, so a
 * drag reaches whatever scrolls around them.
 */
@Composable
internal fun LyricsLines(
    lyrics: Lyrics,
    tint: Color,
    onShareLine: (Int) -> Unit,
    modifier: Modifier = Modifier,
    followsOnly: Boolean = false,
) {
    val player = LocalAppContainer.current.playerController
    val positionMs = player.positionMs.collectAsStateWithLifecycle()
    val activeIndexState = remember(lyrics) {
        derivedStateOf {
            if (lyrics.synced) activeLineIndex(lyrics.lines, positionMs.value) else -1
        }
    }
    val activeIndex = activeIndexState.value

    BoxWithConstraints(modifier = modifier) {
        val density = LocalDensity.current
        val focusHeight = maxHeight * FOCUS_FRACTION
        val focusOffsetPixels = with(density) { focusHeight.toPx() }
        val listState = rememberLazyListState(initialFirstVisibleItemIndex = (activeIndex + 1).coerceAtLeast(0))
        val isFollowing = rememberAutoFollow(listState)

        LaunchedEffect(activeIndex, isFollowing.value) {
            val canFollow = isFollowing.value && activeIndex >= 0 && lyrics.lines[activeIndex].text.isNotEmpty()
            if (canFollow) {
                listState.scrollLineToFocus(lineIndex = activeIndex, focusOffsetPixels = focusOffsetPixels)
            }
        }

        // Plain lyrics never follow, so they stay draggable or their later lines could not be read.
        val isDraggable = !followsOnly || !lyrics.synced
        LazyColumn(state = listState, userScrollEnabled = isDraggable, modifier = Modifier.fadingEdges()) {
            item { Spacer(Modifier.height(if (lyrics.synced) focusHeight else 24.dp)) }
            itemsIndexed(lyrics.lines) { index, line ->
                LyricLineRow(
                    line = line,
                    position = linePosition(index, activeIndex),
                    tint = tint,
                    isSynced = lyrics.synced,
                    onClick = {
                        isFollowing.value = true
                        player.seekTo(line.startMs)
                    },
                    onLongClick = { onShareLine(index) },
                )
            }
            item { Spacer(Modifier.height(if (lyrics.synced) maxHeight else 24.dp)) }
        }
    }
}

private fun linePosition(index: Int, activeIndex: Int): LinePosition {
    if (index == activeIndex) {
        return LinePosition.Active
    }
    if (index < activeIndex) {
        return LinePosition.Past
    }
    return LinePosition.Upcoming
}

/** Follows the active line until the user drags the list; following resumes a few seconds after they let go. */
@Composable
private fun rememberAutoFollow(listState: LazyListState): MutableState<Boolean> {
    val isFollowing = remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collectLatest { interaction ->
            if (interaction is DragInteraction.Start) {
                isFollowing.value = false
            }
            if (interaction is DragInteraction.Stop || interaction is DragInteraction.Cancel) {
                delay(RESUME_FOLLOW_DELAY_MS)
                isFollowing.value = true
            }
        }
    }
    return isFollowing
}

// Item 0 is the top spacer, so line N is item N + 1. Offsets are measured from the list's start.
private suspend fun LazyListState.scrollLineToFocus(lineIndex: Int, focusOffsetPixels: Float) {
    val itemIndex = lineIndex + 1
    var item = layoutInfo.visibleItemsInfo.firstOrNull { info -> info.index == itemIndex }
    if (item == null) {
        animateScrollToItem(itemIndex)
        item = layoutInfo.visibleItemsInfo.firstOrNull { info -> info.index == itemIndex }
    }
    if (item == null) {
        return
    }
    val distance = item.offset - focusOffsetPixels
    animateScrollBy(distance, tween(FOLLOW_SCROLL_MS, easing = EmphasizedEasing))
}

@Composable
private fun LyricLineRow(
    line: LyricLine,
    position: LinePosition,
    tint: Color,
    isSynced: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    if (line.text.isEmpty()) {
        Spacer(Modifier.height(20.dp))
        return
    }
    if (!isSynced) {
        PlainLine(line.text, tint, onLongClick)
        return
    }
    SyncedLine(line.text, position, tint, onClick, onLongClick)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlainLine(text: String, tint: Color, onLongClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        color = lineColor(LinePosition.Active, tint),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = {},
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            )
            .padding(vertical = 6.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SyncedLine(text: String, position: LinePosition, tint: Color, onClick: () -> Unit, onLongClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    val color by animateColorAsState(lineColor(position, tint), tween(HIGHLIGHT_MS), label = "lyricLineColor")
    val scale by animateFloatAsState(
        targetValue = if (position == LinePosition.Active) 1f else INACTIVE_LINE_SCALE,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
        label = "lyricLineScale",
    )
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
        color = color,
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interactionSource)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            )
            .padding(vertical = 10.dp),
    )
}

// The cover color tints every line; the active one is nearly white, the rest step back from it.
private fun lineColor(position: LinePosition, tint: Color): Color {
    if (position == LinePosition.Active) {
        return lerp(tint, Color.White, ACTIVE_WHITENESS)
    }
    if (position == LinePosition.Upcoming) {
        return lerp(tint, Color.White, UPCOMING_WHITENESS).copy(alpha = UPCOMING_ALPHA)
    }
    return lerp(tint, Color.White, PAST_WHITENESS).copy(alpha = PAST_ALPHA)
}

// Lines fade out under the top and bottom edges instead of being cut off.
private fun Modifier.fadingEdges(): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Transparent,
                    EDGE_FADE_FRACTION to Color.Black,
                    1f - EDGE_FADE_FRACTION to Color.Black,
                    1f to Color.Transparent,
                ),
                blendMode = BlendMode.DstIn,
            )
        }
