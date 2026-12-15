package dev.letsmoe.drift.ui.screens.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

private val GlyphSize = 36.dp
private const val STROKE_UNIT = 0.07f

private const val HOLE_LOOP_MILLIS = 3_200
private const val HOLE_RING_COUNT = 3
private const val HOLE_OUTER_RADIUS = 0.46f

private const val ERA_SWEEP_MILLIS = 6_000
private const val ERA_DIAL_RADIUS = 0.42f
private const val ERA_MINUTE_HAND = 0.32f
private const val ERA_HOUR_HAND = 0.2f
private const val ERA_HOUR_SPEED = 12f
private const val ERA_TICK_COUNT = 4

private const val JAM_BAR_COUNT = 5
private const val JAM_LOOP_MILLIS = 1_400
private const val JAM_BAR_WIDTH = 0.1f
private const val JAM_BAR_MIN = 0.18f
private const val JAM_BAR_MAX = 0.8f

private const val RECAP_LOOP_MILLIS = 2_400
private const val RECAP_BAR_COUNT = 7
private const val RECAP_BAR_WIDTH = 0.075f
private const val RECAP_SIDE_MARGIN = 0.08f
private const val RECAP_BASELINE_OFFSET = 0.36f
private const val RECAP_BASELINE_ALPHA = 0.5f
private const val RECAP_BAR_ALPHA = 0.7f
private const val RECAP_RIPPLE_LAG = 0.8f
private const val RECAP_SWING_FLOOR = 0.65f
private const val RECAP_STUB_LEVEL = 0.15f
private const val RECAP_MAX_HEIGHT = 0.78f
private val RecapBarLevels = listOf(0.45f, 0.7f, 0.55f, 0.85f, 0.6f, 0.75f, 1f)

private const val FULL_TURN = 360f
private const val TWO_PI = (2 * PI).toFloat()

/** A hole seen from above: rings that shrink toward the middle one after another, as if falling in. */
@Composable
fun RabbitHoleGlyph(color: Color, modifier: Modifier = Modifier, size: Dp = GlyphSize) {
    val transition = rememberInfiniteTransition(label = "rabbitHoleGlyph")
    val fall by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(HOLE_LOOP_MILLIS, easing = LinearEasing)),
        label = "fall",
    )
    Canvas(modifier = modifier.size(size)) {
        val unit = this.size.minDimension
        repeat(HOLE_RING_COUNT) { ringIndex ->
            val phase = (fall + ringIndex.toFloat() / HOLE_RING_COUNT) % 1f
            val fade = sin(phase * PI.toFloat())
            drawCircle(
                color = color.copy(alpha = color.alpha * fade),
                radius = unit * HOLE_OUTER_RADIUS * (1f - phase),
                style = Stroke(width = unit * STROKE_UNIT),
            )
        }
        drawCircle(color = color, radius = unit * STROKE_UNIT * 1.2f)
    }
}

/** A dial whose long hand sweeps while the short one crawls the other way round, time passing by decades. */
@Composable
fun EraGlyph(color: Color, modifier: Modifier = Modifier, size: Dp = GlyphSize) {
    val transition = rememberInfiniteTransition(label = "eraGlyph")
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = FULL_TURN,
        animationSpec = infiniteRepeatable(tween(ERA_SWEEP_MILLIS, easing = LinearEasing)),
        label = "sweep",
    )
    Canvas(modifier = modifier.size(size)) {
        val unit = this.size.minDimension
        val stroke = Stroke(width = unit * STROKE_UNIT, cap = StrokeCap.Round)
        drawCircle(color = color, radius = unit * ERA_DIAL_RADIUS, style = stroke)
        drawDialTicks(color, unit)
        drawHand(color, unit * ERA_MINUTE_HAND, sweep, stroke)
        drawHand(color, unit * ERA_HOUR_HAND, -sweep / ERA_HOUR_SPEED, stroke)
    }
}

private fun DrawScope.drawDialTicks(color: Color, unit: Float) {
    repeat(ERA_TICK_COUNT) { tickIndex ->
        rotate(degrees = tickIndex * FULL_TURN / ERA_TICK_COUNT, pivot = center) {
            drawLine(
                color = color,
                start = Offset(center.x, center.y - unit * ERA_DIAL_RADIUS * 0.82f),
                end = Offset(center.x, center.y - unit * ERA_DIAL_RADIUS * 0.66f),
                strokeWidth = unit * STROKE_UNIT * 0.7f,
                cap = StrokeCap.Round,
            )
        }
    }
}

private fun DrawScope.drawHand(color: Color, length: Float, degrees: Float, stroke: Stroke) {
    rotate(degrees = degrees, pivot = center) {
        drawLine(
            color = color,
            start = center,
            end = Offset(center.x, center.y - length),
            strokeWidth = stroke.width,
            cap = StrokeCap.Round,
        )
    }
}

/** Sound bars that bounce out of step, one voice per bar. */
@Composable
fun JamGlyph(color: Color, modifier: Modifier = Modifier, size: Dp = GlyphSize) {
    val transition = rememberInfiniteTransition(label = "jamGlyph")
    val beat by transition.animateFloat(
        initialValue = 0f,
        targetValue = TWO_PI,
        animationSpec = infiniteRepeatable(tween(JAM_LOOP_MILLIS, easing = LinearEasing)),
        label = "beat",
    )
    Canvas(modifier = modifier.size(size)) {
        val unit = this.size.minDimension
        val gap = (unit - JAM_BAR_COUNT * unit * JAM_BAR_WIDTH) / (JAM_BAR_COUNT + 1)
        repeat(JAM_BAR_COUNT) { barIndex ->
            val wave = (sin(beat + barIndex * 1.7f) + 1f) / 2f
            val height = unit * (JAM_BAR_MIN + (JAM_BAR_MAX - JAM_BAR_MIN) * wave)
            val x = gap + barIndex * (gap + unit * JAM_BAR_WIDTH) + unit * JAM_BAR_WIDTH / 2
            drawLine(
                color = color,
                start = Offset(x, center.y - height / 2),
                end = Offset(x, center.y + height / 2),
                strokeWidth = unit * JAM_BAR_WIDTH,
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * A week as a small bar chart on a baseline: seven rounded bars that ripple up and down like a
 * level meter, today's bar (the last) at full strength and the others softer. Bars never shrink
 * below a stub, so there is always a chart to read.
 */
@Composable
fun RecapGlyph(color: Color, modifier: Modifier = Modifier, size: Dp = GlyphSize) {
    val transition = rememberInfiniteTransition(label = "recapGlyph")
    val ripple by transition.animateFloat(
        initialValue = 0f,
        targetValue = TWO_PI,
        animationSpec = infiniteRepeatable(tween(RECAP_LOOP_MILLIS, easing = LinearEasing)),
        label = "ripple",
    )
    Canvas(modifier = modifier.size(size)) {
        val unit = this.size.minDimension
        drawRecapBaseline(color, unit)
        repeat(RECAP_BAR_COUNT) { barIndex ->
            drawRecapBar(color, unit, barIndex, ripple)
        }
    }
}

private fun DrawScope.drawRecapBaseline(color: Color, unit: Float) {
    val baselineY = center.y + unit * RECAP_BASELINE_OFFSET
    drawLine(
        color = color.copy(alpha = color.alpha * RECAP_BASELINE_ALPHA),
        start = Offset(unit * RECAP_SIDE_MARGIN, baselineY),
        end = Offset(unit * (1f - RECAP_SIDE_MARGIN), baselineY),
        strokeWidth = unit * STROKE_UNIT * 0.8f,
        cap = StrokeCap.Round,
    )
}

private fun DrawScope.drawRecapBar(color: Color, unit: Float, barIndex: Int, ripple: Float) {
    val barWidth = unit * RECAP_BAR_WIDTH
    val span = unit * (1f - 2 * RECAP_SIDE_MARGIN)
    val gap = (span - RECAP_BAR_COUNT * barWidth) / (RECAP_BAR_COUNT - 1)
    val left = unit * RECAP_SIDE_MARGIN + barIndex * (barWidth + gap)
    val swing = (sin(ripple - barIndex * RECAP_RIPPLE_LAG) + 1f) / 2f
    val level = RecapBarLevels[barIndex] * (RECAP_SWING_FLOOR + (1f - RECAP_SWING_FLOOR) * swing)
    val height = unit * RECAP_MAX_HEIGHT * level.coerceAtLeast(RECAP_STUB_LEVEL)
    val baselineY = center.y + unit * RECAP_BASELINE_OFFSET - unit * STROKE_UNIT * 1.4f
    var alpha = RECAP_BAR_ALPHA
    if (barIndex == RECAP_BAR_COUNT - 1) {
        alpha = 1f
    }
    drawRoundRect(
        color = color.copy(alpha = color.alpha * alpha),
        topLeft = Offset(left, baselineY - height),
        size = Size(barWidth, height),
        cornerRadius = CornerRadius(barWidth / 2f),
    )
}
