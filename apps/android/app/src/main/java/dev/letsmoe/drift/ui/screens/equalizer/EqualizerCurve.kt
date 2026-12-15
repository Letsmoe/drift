package dev.letsmoe.drift.ui.screens.equalizer

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.sound.EQUALIZER_BAND_FREQUENCIES_HZ
import dev.letsmoe.drift.sound.EQUALIZER_GAIN_LIMIT_DECIBELS
import dev.letsmoe.drift.sound.curveFrequencies
import dev.letsmoe.drift.sound.equalizerResponseDecibels
import dev.letsmoe.drift.ui.theme.DriftTheme
import kotlin.math.ln

private const val CURVE_POINTS = 96
private const val LOWEST_HZ = 20.0
private const val HIGHEST_HZ = 20_000.0
private val GRID_DECIBELS = listOf(-12f, -6f, 0f, 6f, 12f)
private val GRID_FREQUENCIES_HZ = listOf(100.0, 1_000.0, 10_000.0)

/**
 * The equaliser's response drawn through its five bands on a log frequency axis, from the same
 * filters the player uses. The bands' gains glide to their new values, so the curve flows when a
 * preset is picked or a slider moves.
 */
@Composable
fun EqualizerCurve(gains: List<Float>, isEnabled: Boolean, modifier: Modifier = Modifier) {
    val glidingGains = gains.map { gain ->
        animateFloatAsState(gain, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "curveGain").value
    }
    val frequencies = remember { curveFrequencies(CURVE_POINTS) }
    val lineColor = curveLineColor(isEnabled)
    val gridColor = DriftTheme.colors.border
    val zeroColor = DriftTheme.colors.borderStrong

    Canvas(modifier = modifier.fillMaxWidth().height(170.dp)) {
        val response = equalizerResponseDecibels(glidingGains, frequencies)
        drawGrid(gridColor, zeroColor)
        drawResponse(frequencies, response, lineColor)
        drawBandDots(glidingGains, lineColor)
    }
}

@Composable
private fun curveLineColor(isEnabled: Boolean): Color {
    if (isEnabled) {
        return DriftTheme.colors.accent
    }
    return DriftTheme.colors.textDim
}

private fun DrawScope.yFor(decibels: Float): Float {
    val padding = 14.dp.toPx()
    val usable = size.height - 2f * padding
    val fraction = (decibels / EQUALIZER_GAIN_LIMIT_DECIBELS + 1f) / 2f
    return padding + (1f - fraction.coerceIn(0f, 1f)) * usable
}

private fun DrawScope.xFor(frequencyHz: Double): Float {
    val fraction = (ln(frequencyHz / LOWEST_HZ) / ln(HIGHEST_HZ / LOWEST_HZ)).toFloat()
    return fraction * size.width
}

private fun DrawScope.drawGrid(gridColor: Color, zeroColor: Color) {
    for (decibels in GRID_DECIBELS) {
        if (decibels == 0f) {
            drawLine(zeroColor, Offset(0f, yFor(0f)), Offset(size.width, yFor(0f)), 1.5.dp.toPx())
            continue
        }
        drawLine(gridColor, Offset(0f, yFor(decibels)), Offset(size.width, yFor(decibels)), 1.dp.toPx())
    }
    for (frequency in GRID_FREQUENCIES_HZ) {
        drawLine(gridColor, Offset(xFor(frequency), 0f), Offset(xFor(frequency), size.height), 1.dp.toPx())
    }
}

private fun DrawScope.drawResponse(frequencies: List<Double>, response: List<Double>, lineColor: Color) {
    val line = Path()
    for (index in response.indices) {
        val x = xFor(frequencies[index])
        val y = yFor(response[index].toFloat())
        if (index == 0) {
            line.moveTo(x, y)
        } else {
            line.lineTo(x, y)
        }
    }
    val fill = Path()
    fill.addPath(line)
    fill.lineTo(size.width, yFor(0f))
    fill.lineTo(0f, yFor(0f))
    fill.close()
    drawPath(fill, Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.30f), lineColor.copy(alpha = 0.02f))))
    drawPath(line, lineColor, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawBandDots(gains: List<Float>, color: Color) {
    val centers = EQUALIZER_BAND_FREQUENCIES_HZ.map { frequency -> frequency.toDouble() }
    val levels = equalizerResponseDecibels(gains, centers)
    for (index in centers.indices) {
        val center = Offset(xFor(centers[index]), yFor(levels[index].toFloat()))
        drawCircle(color.copy(alpha = 0.25f), 9.dp.toPx(), center)
        drawCircle(color, 4.5.dp.toPx(), center)
    }
}
