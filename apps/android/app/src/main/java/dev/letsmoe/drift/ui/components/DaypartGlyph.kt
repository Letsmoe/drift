package dev.letsmoe.drift.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.Daypart
import dev.letsmoe.drift.ui.theme.DriftTheme
import kotlin.math.cos
import kotlin.math.sin

private val GlyphSize = 20.dp
private const val SPIN_MILLIS = 14_000
private const val PULSE_MILLIS = 2_200
private const val RAY_COUNT = 8
private const val SUN_RADIUS = 0.2f
private const val RAY_START = 1.55f
private const val RAY_WIDTH = 0.08f
private const val RAY_LENGTH_CALM = 0.12f
private const val RAY_LENGTH_BRIGHT = 0.2f
private const val HORIZON = 0.66f
private const val SETTING_SUN_TRAVEL = 0.1f
private const val MOON_SWAY_DEGREES = 8f
private const val STAR_RADIUS = 0.045f

/**
 * A tiny sun or moon for the part of the day: a slow turning sun by day, a sun with breathing rays
 * in the morning, one sinking into the horizon in the evening and a swaying moon with a twinkling
 * star at night.
 */
@Composable
fun DaypartGlyph(
    daypart: Daypart,
    modifier: Modifier = Modifier,
    size: Dp = GlyphSize,
    color: Color = DriftTheme.colors.accent,
) {
    val transition = rememberInfiniteTransition(label = "daypartGlyph")
    val turn by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(SPIN_MILLIS, easing = LinearEasing)),
        label = "turn",
    )
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(PULSE_MILLIS, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse",
    )
    Canvas(modifier = modifier.size(size)) {
        when (daypart) {
            Daypart.Morning -> drawSun(color, center, rotationDegrees = 0f, rayLength = rayLengthAt(pulse))
            Daypart.Day -> drawSun(color, center, rotationDegrees = turn, rayLength = RAY_LENGTH_BRIGHT)
            Daypart.Evening -> drawSettingSun(color, pulse)
            Daypart.Night -> drawMoon(color, pulse)
        }
    }
}

private fun rayLengthAt(pulse: Float): Float = RAY_LENGTH_CALM + (RAY_LENGTH_BRIGHT - RAY_LENGTH_CALM) * pulse

private fun DrawScope.drawSun(color: Color, sunCenter: Offset, rotationDegrees: Float, rayLength: Float) {
    val unit = size.minDimension
    drawCircle(color = color, radius = unit * SUN_RADIUS, center = sunCenter)
    rotate(degrees = rotationDegrees, pivot = sunCenter) {
        for (index in 0 until RAY_COUNT) {
            val angle = Math.PI * 2 * index / RAY_COUNT
            val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
            drawLine(
                color = color,
                start = sunCenter + direction * (unit * SUN_RADIUS * RAY_START),
                end = sunCenter + direction * (unit * (SUN_RADIUS * RAY_START + rayLength)),
                strokeWidth = unit * RAY_WIDTH,
                cap = StrokeCap.Round,
            )
        }
    }
}

// The sun sinks as the pulse rises; whatever falls below the horizon line is cut away.
private fun DrawScope.drawSettingSun(color: Color, pulse: Float) {
    val unit = size.minDimension
    val horizonY = unit * HORIZON
    val sunCenter = Offset(size.width / 2, horizonY - unit * SETTING_SUN_TRAVEL * (1f - pulse))
    clipRect(bottom = horizonY) {
        drawSun(color, sunCenter, rotationDegrees = 0f, rayLength = RAY_LENGTH_CALM)
    }
    drawLine(
        color = color,
        start = Offset(unit * 0.1f, horizonY + unit * 0.12f),
        end = Offset(unit * 0.9f, horizonY + unit * 0.12f),
        strokeWidth = unit * RAY_WIDTH,
        cap = StrokeCap.Round,
    )
}

private fun DrawScope.drawMoon(color: Color, pulse: Float) {
    val unit = size.minDimension
    val moon = Path.combine(
        operation = PathOperation.Difference,
        path1 = circlePath(Offset(unit * 0.46f, unit * 0.52f), unit * 0.34f),
        path2 = circlePath(Offset(unit * 0.62f, unit * 0.4f), unit * 0.3f),
    )
    rotate(degrees = (pulse - 0.5f) * MOON_SWAY_DEGREES, pivot = center) {
        drawPath(path = moon, color = color)
    }
    drawCircle(color = color.copy(alpha = 0.35f + 0.65f * pulse), radius = unit * STAR_RADIUS, center = Offset(unit * 0.8f, unit * 0.2f))
}

private fun circlePath(circleCenter: Offset, radius: Float): Path =
    Path().apply {
        addOval(Rect(center = circleCenter, radius = radius))
    }
