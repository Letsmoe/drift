package dev.letsmoe.drift.ui.screens.library

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.library.LibraryTileKind
import dev.letsmoe.drift.ui.icons.DriftIcons

private const val PULSE_MS = 1_600
private const val PULSE_END_SCALE = 1.28f
private const val TWINKLE_MS = 2_200
private const val TWINKLE_LOW_SCALE = 0.82f
private const val TWINKLE_LOW_ALPHA = 0.7f
private const val RING_STROKE_DP = 2

/** What animates around a tile's icon while the tile is live: a jam sends out rings, a download spins. */
@Composable
fun TileGlyphHalo(kind: LibraryTileKind, isLive: Boolean, tint: Color) {
    if (!isLive) {
        return
    }
    if (kind == LibraryTileKind.Jam) {
        PulsingRing(tint = tint)
    }
    if (kind == LibraryTileKind.Downloads) {
        CircularProgressIndicator(
            modifier = Modifier.size(40.dp),
            color = tint,
            trackColor = Color.Transparent,
            strokeWidth = RING_STROKE_DP.dp,
        )
    }
}

/** A ring that grows from the icon and fades out, over and over, like a signal being sent. */
@Composable
private fun PulsingRing(tint: Color) {
    val transition = rememberInfiniteTransition(label = "jamTilePulse")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(PULSE_MS, easing = LinearEasing)),
        label = "pulseProgress",
    )
    Canvas(modifier = Modifier.size(40.dp)) {
        val radius = size.minDimension / 2 * (0.9f + (PULSE_END_SCALE - 0.9f) * progress)
        drawCircle(
            color = tint.copy(alpha = 0.6f * (1f - progress)),
            radius = radius,
            style = Stroke(width = RING_STROKE_DP.dp.toPx()),
        )
    }
}

/** The sparkle of the smart playlist tile: it breathes slowly, so the tile feels like it computes something. */
@Composable
fun TwinklingSparkle(tint: Color) {
    val transition = rememberInfiniteTransition(label = "smartTileTwinkle")
    val breath by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(TWINKLE_MS, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breath",
    )
    Icon(
        imageVector = DriftIcons.Sparkle.filled,
        contentDescription = null,
        tint = tint,
        modifier = Modifier
            .size(20.dp)
            .graphicsLayer {
                val scale = TWINKLE_LOW_SCALE + (1f - TWINKLE_LOW_SCALE) * breath
                scaleX = scale
                scaleY = scale
                alpha = TWINKLE_LOW_ALPHA + (1f - TWINKLE_LOW_ALPHA) * breath
            },
    )
}
