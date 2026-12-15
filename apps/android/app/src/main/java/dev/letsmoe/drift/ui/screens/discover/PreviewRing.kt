package dev.letsmoe.drift.ui.screens.discover

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.discover.PreviewPlayback
import dev.letsmoe.drift.discover.previewProgress
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.theme.DriftTheme

private val RingSize = 44.dp
private val RingStroke = 3.dp
private const val START_ANGLE = -90f
private const val FULL_CIRCLE = 360f

/**
 * A ring that fills as the preview plays, with a play or pause mark inside; tapping it pauses or
 * continues. [playback] is read while drawing, so the ticking position never recomposes anything
 * but the canvas. A page that is not the playing one shows an empty ring.
 */
@Composable
fun PreviewRing(
    videoId: String,
    playback: State<PreviewPlayback>,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isShowingPlayback = remember(videoId) { derivedStateOf { playback.value.videoId == videoId } }
    val isPlaying by remember(videoId) { derivedStateOf { isShowingPlayback.value && playback.value.isPlaying } }
    val trackColor = Color.White.copy(alpha = 0.22f)
    val progressColor = DriftTheme.colors.accent
    Box(
        modifier = modifier
            .size(RingSize)
            .pressScaleClickable(onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(RingSize)) {
            val inset = RingStroke.toPx() / 2
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val stroke = Stroke(width = RingStroke.toPx(), cap = StrokeCap.Round)
            drawArc(trackColor, 0f, FULL_CIRCLE, useCenter = false, topLeft = Offset(inset, inset), size = arcSize, style = stroke)
            val sweep = ringProgress(playback.value, videoId) * FULL_CIRCLE
            drawArc(progressColor, START_ANGLE, sweep, useCenter = false, topLeft = Offset(inset, inset), size = arcSize, style = stroke)
        }
        RingMark(isPlaying)
    }
}

@Composable
private fun RingMark(isPlaying: Boolean) {
    var icon = DriftIcons.Play.filled
    var description = "Play preview"
    if (isPlaying) {
        icon = DriftIcons.Pause.filled
        description = "Pause preview"
    }
    Icon(imageVector = icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(18.dp))
}

private fun ringProgress(playback: PreviewPlayback, videoId: String): Float {
    val window = playback.window
    if (playback.videoId != videoId || window == null) {
        return 0f
    }
    return previewProgress(playback.positionMs, window)
}
