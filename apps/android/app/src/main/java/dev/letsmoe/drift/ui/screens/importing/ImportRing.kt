package dev.letsmoe.drift.ui.screens.importing

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.theme.SurfaceHover

private const val RING_GLIDE_MS = 600
private const val SPIN_MS = 1400
private const val PULSE_MS = 1100
private const val PULSE_SCALE = 1.06f
private const val START_ANGLE = -90f
private const val SPIN_SWEEP = 80f

/**
 * The provider's tile inside a ring. The ring fills with [fraction], or spins while the total is
 * not known yet; the tile breathes so the screen never looks stalled.
 */
@Composable
fun ImportRing(
    provider: ImportProvider,
    fraction: Float,
    isIndeterminate: Boolean,
    modifier: Modifier = Modifier,
) {
    val brand = brandOf(provider)
    val glidingFraction by animateFloatAsState(fraction, tween(RING_GLIDE_MS, easing = EmphasizedEasing), label = "ringFraction")
    val transition = rememberInfiniteTransition(label = "ring")
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(SPIN_MS, easing = LinearEasing)),
        label = "spin",
    )
    val pulse by transition.animateFloat(
        initialValue = 1f,
        targetValue = PULSE_SCALE,
        animationSpec = infiniteRepeatable(tween(PULSE_MS), RepeatMode.Reverse),
        label = "pulse",
    )
    Box(modifier = modifier.size(176.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(176.dp)) {
            val strokeWidth = 10.dp.toPx()
            val inset = strokeWidth / 2f
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            val topLeft = Offset(inset, inset)
            drawArc(SurfaceHover, 0f, 360f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(strokeWidth))
            val arcBrush = Brush.sweepGradient(listOf(brand.deep, brand.bright, brand.deep))
            if (isIndeterminate) {
                drawArc(brand.bright, START_ANGLE + spin, SPIN_SWEEP, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(strokeWidth, cap = StrokeCap.Round))
                return@Canvas
            }
            drawArc(arcBrush, START_ANGLE, 360f * glidingFraction, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(strokeWidth, cap = StrokeCap.Round))
        }
        ProviderTile(
            provider = provider,
            size = 84.dp,
            modifier = Modifier.graphicsLayer {
                scaleX = pulse
                scaleY = pulse
            },
        )
    }
}
