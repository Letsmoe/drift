package dev.letsmoe.drift.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.ui.theme.DriftTheme

private val GlyphSize = 20.dp
private const val SPIN_MILLIS = 9_000
private const val RECORD_RADIUS = 0.42f
private const val RIM_WIDTH = 0.08f
private const val LABEL_RADIUS = 0.12f
private const val GROOVE_RADIUS = 0.26f
private const val GROOVE_START_DEGREES = 200f
private const val GROOVE_SWEEP_DEGREES = 70f

/** A tiny slowly turning record with one groove shining, before a "Deep cuts from" title. */
@Composable
fun DeepCutGlyph(
    modifier: Modifier = Modifier,
    size: Dp = GlyphSize,
    color: Color = DriftTheme.colors.accent,
) {
    val transition = rememberInfiniteTransition(label = "deepCutGlyph")
    val turn by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(SPIN_MILLIS, easing = LinearEasing)),
        label = "turn",
    )
    Canvas(modifier = modifier.size(size)) {
        val unit = this.size.minDimension
        drawCircle(color = color, radius = unit * RECORD_RADIUS, style = Stroke(width = unit * RIM_WIDTH))
        drawCircle(color = color, radius = unit * LABEL_RADIUS)
        rotate(degrees = turn, pivot = center) {
            val grooveDiameter = unit * GROOVE_RADIUS * 2
            drawArc(
                color = color,
                startAngle = GROOVE_START_DEGREES,
                sweepAngle = GROOVE_SWEEP_DEGREES,
                useCenter = false,
                topLeft = Offset(center.x - grooveDiameter / 2, center.y - grooveDiameter / 2),
                size = Size(grooveDiameter, grooveDiameter),
                style = Stroke(width = unit * RIM_WIDTH, cap = StrokeCap.Round),
            )
        }
    }
}
