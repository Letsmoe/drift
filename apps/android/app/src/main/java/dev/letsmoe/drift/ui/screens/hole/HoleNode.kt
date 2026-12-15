package dev.letsmoe.drift.ui.screens.hole

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.HoleStep
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.hole.BranchChoice
import dev.letsmoe.drift.hole.RailSegments
import dev.letsmoe.drift.hole.branchChoices
import dev.letsmoe.drift.hole.railSegments
import dev.letsmoe.drift.ui.components.Cover
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.theme.DriftTheme
import kotlinx.coroutines.delay

private val PhotoSize = 64.dp
private val BranchSize = 34.dp
private val NodeTopPadding = 12.dp
private val RailStroke = 3.dp

/** Where the rail runs, from the start of a node. */
internal val RailCenterX = 16.dp + PhotoSize / 2
internal val PhotoCenterY = NodeTopPadding + PhotoSize / 2

private const val GROW_IN_MS = 650
private const val GROW_FROM_SCALE = 0.9f
private val GROW_FROM_OFFSET = 28.dp
private const val DIMMED_ALPHA = 0.35f
private const val COLOR_FADE_MS = 420

/** What a node shows besides its step. */
internal data class NodeState(
    val isFirst: Boolean,
    val hasLineBelow: Boolean,
    val isCurrent: Boolean,
    /** The line above this node is lit: playback reached it. */
    val isLineAbovePassed: Boolean,
    /** The line below this node is lit: playback reached the next one. */
    val isLineBelowPassed: Boolean,
    /** The step is about to be replaced because an earlier one swapped its branch. */
    val isDimmed: Boolean,
    /** A branch swap is running at this node, so its alternatives wait. */
    val isSwitching: Boolean,
    val playingVideoId: String?,
    val previousArtistName: String,
)

/**
 * One stop of the chain: the artist's photo on the rail, their name, three song chips and the
 * other candidates as small avatars on the right. It grows in the first time it is shown, after
 * [revealDelayMillis], while its part of the rail draws itself downwards; [onRevealed] reports
 * that so scrolling it back in does not repeat that.
 */
@Composable
internal fun HoleNode(
    step: HoleStep,
    state: NodeState,
    alreadyRevealed: Boolean,
    revealDelayMillis: Int,
    onRevealed: () -> Unit,
    onOpenArtist: () -> Unit,
    onPlayTrack: (trackIndex: Int) -> Unit,
    onChoose: (BranchChoice) -> Unit,
    modifier: Modifier = Modifier,
) {
    val reveal = remember { Animatable(if (alreadyRevealed) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (reveal.value < 1f) {
            delay(revealDelayMillis.toLong())
            reveal.animateTo(1f, tween(GROW_IN_MS, easing = EmphasizedEasing))
        }
        onRevealed()
    }
    val dimAlpha by animateFloatAsState(
        targetValue = if (state.isDimmed) DIMMED_ALPHA else 1f,
        animationSpec = tween(COLOR_FADE_MS),
        label = "holeNodeDim",
    )
    val litColor = MaterialTheme.colorScheme.primary
    val idleColor = DriftTheme.colors.borderStrong
    val upperColor by animateColorAsState(pick(state.isLineAbovePassed, litColor, idleColor), tween(COLOR_FADE_MS), label = "upperRail")
    val lowerColor by animateColorAsState(pick(state.isLineBelowPassed, litColor, idleColor), tween(COLOR_FADE_MS), label = "lowerRail")
    val density = LocalDensity.current
    val growOffsetPixels = with(density) { GROW_FROM_OFFSET.toPx() }

    Box(
        modifier = modifier.drawBehind {
            val segments = railSegments(
                height = size.height,
                centerY = PhotoCenterY.toPx(),
                isFirst = state.isFirst,
                hasLineBelow = state.hasLineBelow,
                progress = reveal.value,
            )
            drawRail(segments, RailCenterX.toPx(), RailStroke.toPx(), upperColor, lowerColor)
        },
    ) {
        Crossfade(
            targetState = step,
            animationSpec = tween(COLOR_FADE_MS),
            label = "holeNodeArtist",
            modifier = Modifier.graphicsLayer {
                val progress = reveal.value
                alpha = progress.coerceIn(0f, 1f) * dimAlpha
                val scale = GROW_FROM_SCALE + (1f - GROW_FROM_SCALE) * progress
                scaleX = scale
                scaleY = scale
                translationY = (1f - progress) * growOffsetPixels
                transformOrigin = TransformOrigin(0f, 0f)
            },
        ) { shownStep ->
            NodeContent(shownStep, state, onOpenArtist, onPlayTrack, onChoose)
        }
    }
}

private fun pick(isLit: Boolean, lit: Color, idle: Color): Color {
    if (isLit) {
        return lit
    }
    return idle
}

private fun DrawScope.drawRail(segments: RailSegments, x: Float, stroke: Float, upperColor: Color, lowerColor: Color) {
    if (segments.upperEnd > segments.upperStart) {
        drawLine(upperColor, Offset(x, segments.upperStart), Offset(x, segments.upperEnd), stroke, StrokeCap.Round)
    }
    if (segments.lowerEnd > segments.lowerStart) {
        drawLine(lowerColor, Offset(x, segments.lowerStart), Offset(x, segments.lowerEnd), stroke, StrokeCap.Round)
    }
}

@Composable
private fun NodeContent(
    step: HoleStep,
    state: NodeState,
    onOpenArtist: () -> Unit,
    onPlayTrack: (trackIndex: Int) -> Unit,
    onChoose: (BranchChoice) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = NodeTopPadding, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ArtistPhoto(step = step, isCurrent = state.isCurrent, onClick = onOpenArtist)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ArtistHeading(step = step, state = state)
            for ((trackIndex, track) in step.tracks.withIndex()) {
                SongChip(
                    track = track,
                    isCurrent = track.videoId == state.playingVideoId,
                    onClick = { onPlayTrack(trackIndex) },
                )
            }
        }
        BranchAvatars(step = step, isEnabled = !state.isSwitching, onChoose = onChoose)
    }
}

@Composable
private fun ArtistPhoto(step: HoleStep, isCurrent: Boolean, onClick: () -> Unit) {
    val ringColor by animateColorAsState(
        targetValue = pick(isCurrent, MaterialTheme.colorScheme.primary, DriftTheme.colors.border),
        animationSpec = tween(COLOR_FADE_MS),
        label = "photoRing",
    )
    Box(
        modifier = Modifier
            .size(PhotoSize)
            .pressScaleClickable(onClick = onClick)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.background)
            .border(width = 2.dp, color = ringColor, shape = CircleShape),
    ) {
        Cover(thumbnails = step.artist.thumbnails, size = PhotoSize, circle = true)
    }
}

@Composable
private fun ArtistHeading(step: HoleStep, state: NodeState) {
    val nameColor by animateColorAsState(
        targetValue = pick(state.isCurrent, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onSurface),
        animationSpec = tween(COLOR_FADE_MS),
        label = "artistName",
    )
    var subtitle = "Where it starts"
    if (!state.isFirst) {
        subtitle = "Fans of ${state.previousArtistName} also like"
    }
    Column(modifier = Modifier.padding(top = 4.dp)) {
        Text(
            text = step.artist.title,
            style = MaterialTheme.typography.titleMedium,
            color = nameColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = DriftTheme.colors.textDim,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SongChip(track: Track, isCurrent: Boolean, onClick: () -> Unit) {
    val background by animateColorAsState(
        targetValue = pick(isCurrent, MaterialTheme.colorScheme.primary.copy(alpha = 0.18f), DriftTheme.colors.surfaceRaised),
        animationSpec = tween(COLOR_FADE_MS),
        label = "chipBackground",
    )
    val textColor = pick(isCurrent, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onSurface)
    Text(
        text = track.title,
        style = MaterialTheme.typography.labelMedium,
        color = textColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .pressScaleClickable(onClick = onClick)
            .clip(CircleShape)
            .background(background)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

/** The candidates the step did not take; tapping one swaps the rest of the chain. */
@Composable
private fun BranchAvatars(step: HoleStep, isEnabled: Boolean, onChoose: (BranchChoice) -> Unit) {
    val choices = branchChoices(step)
    if (choices.isEmpty()) {
        return
    }
    val alpha by animateFloatAsState(
        targetValue = pickFloat(isEnabled, 1f, DIMMED_ALPHA),
        animationSpec = tween(COLOR_FADE_MS),
        label = "branchAlpha",
    )
    Column(
        modifier = Modifier.graphicsLayer { this.alpha = alpha }.padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        for (choice in choices) {
            BranchAvatar(choice = choice, isEnabled = isEnabled, onClick = { onChoose(choice) })
        }
    }
}

private fun pickFloat(isFirst: Boolean, first: Float, second: Float): Float {
    if (isFirst) {
        return first
    }
    return second
}

@Composable
private fun BranchAvatar(choice: BranchChoice, isEnabled: Boolean, onClick: () -> Unit) {
    val avatarModifier = Modifier
        .semantics { contentDescription = "Go to ${choice.artist.title} instead" }
        .size(BranchSize)
        .clip(CircleShape)
        .border(1.dp, DriftTheme.colors.borderStrong, CircleShape)
    var clickable = avatarModifier
    if (isEnabled) {
        clickable = avatarModifier.pressScaleClickable(onClick = onClick, pressedScale = 0.88f)
    }
    Box(modifier = clickable) {
        Cover(thumbnails = choice.artist.thumbnails, size = BranchSize, circle = true)
    }
}
