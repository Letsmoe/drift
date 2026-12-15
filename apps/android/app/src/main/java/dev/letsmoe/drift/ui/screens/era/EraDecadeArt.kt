package dev.letsmoe.drift.ui.screens.era

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import dev.letsmoe.drift.era.EraLook
import dev.letsmoe.drift.era.EraPalette

/** Turns the opaque ARGB colours of the era model into Compose colours. */
internal fun eraColor(argb: Long): Color = Color(argb.toInt())

/**
 * The picture on a decade's card, drawn from shapes only. [reveal] is 0 while the card sits
 * aside and 1 when it is the chosen one; each look moves a little with it (a record turns, a sun
 * rises, bubbles swell).
 */
@Composable
fun EraDecadeArt(palette: EraPalette, reveal: () -> Float, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val progress = reveal()
        when (palette.look) {
            EraLook.Diner -> drawDiner(progress)
            EraLook.Psychedelic -> drawPsychedelic(progress)
            EraLook.Disco -> drawDisco(progress)
            EraLook.Synthwave -> drawSynthwave(progress)
            EraLook.Grunge -> drawGrunge(progress)
            EraLook.Chrome -> drawChrome(progress)
            EraLook.Flat -> drawFlat(progress)
            EraLook.Modern -> drawModern(eraColor(palette.accent), progress)
        }
    }
}

private fun DrawScope.drawDiner(reveal: Float) {
    drawCheckerStrip(top = size.height * 0.5f)
    val center = Offset(size.width * 0.62f, size.height * 0.27f)
    val radius = size.width * 0.3f
    rotate(degrees = reveal * 80f, pivot = center) {
        drawCircle(color = Color(0xFF2B2B33), radius = radius, center = center)
        for (ring in listOf(0.86f, 0.72f, 0.58f)) {
            drawCircle(Color.White.copy(alpha = 0.14f), radius * ring, center, style = Stroke(width = 1.5f))
        }
        drawCircle(color = Color(0xFFFF8FAB), radius = radius * 0.36f, center = center)
        drawCircle(color = Color.White, radius = radius * 0.05f, center = center + Offset(radius * 0.22f, 0f))
    }
    drawCircle(color = Color(0xFF2B2B33), radius = radius * 0.06f, center = center)
}

private fun DrawScope.drawCheckerStrip(top: Float) {
    val tile = size.width / 10f
    for (row in 0 until 2) {
        for (column in 0 until 10) {
            if ((row + column) % 2 == 0) {
                continue
            }
            drawRect(
                color = Color.White.copy(alpha = 0.55f),
                topLeft = Offset(column * tile, top + row * tile),
                size = Size(tile, tile),
            )
        }
    }
}

private fun DrawScope.drawPsychedelic(reveal: Float) {
    val center = Offset(size.width * 0.68f, size.height * 0.3f)
    val colors = listOf(0xFFFFD23F, 0xFFFF2E93, 0xFFFF8A1F, 0xFF7B2FF2, 0xFFFFD23F, 0xFFFF2E93)
    val spread = 1f + 0.12f * reveal
    for ((ringIndex, argb) in colors.withIndex()) {
        val radius = size.width * (0.66f - ringIndex * 0.105f) * spread
        drawCircle(color = eraColor(argb), radius = radius, center = center)
    }
    drawCircle(color = Color.White.copy(alpha = 0.9f), radius = size.width * 0.03f, center = center)
}

private fun DrawScope.drawDisco(reveal: Float) {
    val center = Offset(size.width * 0.5f, size.height * 0.46f)
    val colors = listOf(0xFFF2B134, 0xFFE36A1F, 0xFFB63A1B, 0xFF6B2412)
    val bandWidth = size.width * 0.075f
    val swell = 0.92f + 0.08f * reveal
    for ((bandIndex, argb) in colors.withIndex()) {
        val radius = size.width * (0.43f - bandIndex * 0.075f) * swell
        drawArc(
            color = eraColor(argb),
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2f, radius * 2f),
            style = Stroke(width = bandWidth),
        )
    }
    drawCircle(color = Color(0xFFFFE3A3), radius = size.width * 0.06f * swell, center = center)
}

private fun DrawScope.drawSynthwave(reveal: Float) {
    val horizon = size.height * 0.55f
    val sunCenter = Offset(size.width * 0.5f, size.height * 0.4f + (1f - reveal) * size.height * 0.07f)
    drawStripedSun(sunCenter, size.width * 0.3f)
    drawRect(
        color = Color(0xFF1A0640).copy(alpha = 0.88f),
        topLeft = Offset(0f, horizon),
        size = Size(size.width, size.height - horizon),
    )
    drawNeonGrid(horizon)
}

private fun DrawScope.drawStripedSun(center: Offset, radius: Float) {
    val brush = Brush.verticalGradient(
        colors = listOf(Color(0xFFFFE066), Color(0xFFFF2E93)),
        startY = center.y - radius,
        endY = center.y + radius,
    )
    var segmentStart = center.y - radius
    for (gapIndex in 0 until 5) {
        val gapStart = center.y + radius * (0.05f + 0.2f * gapIndex)
        val gapEnd = gapStart + radius * (0.02f + 0.03f * gapIndex)
        clipRect(top = segmentStart, bottom = gapStart) { drawCircle(brush, radius, center) }
        segmentStart = gapEnd
    }
    clipRect(top = segmentStart, bottom = center.y + radius) { drawCircle(brush, radius, center) }
}

private fun DrawScope.drawNeonGrid(horizon: Float) {
    val neon = Color(0xFF22D3EE)
    val vanishingPoint = Offset(size.width / 2f, horizon)
    for (lane in -6..6) {
        drawLine(neon.copy(alpha = 0.45f), vanishingPoint, Offset(size.width / 2f + lane * size.width * 0.22f, size.height), 1.5f)
    }
    for (line in 1..5) {
        val fraction = line / 5f
        val y = horizon + (size.height - horizon) * fraction * fraction
        drawLine(neon.copy(alpha = 0.4f), Offset(0f, y), Offset(size.width, y), 1.5f)
    }
    drawLine(neon, Offset(0f, horizon), Offset(size.width, horizon), 3f)
}

private fun DrawScope.drawGrunge(reveal: Float) {
    drawDotGrid()
    drawZigzag()
    val corner = Offset(size.width * 0.75f, size.height * 0.2f)
    rotate(degrees = reveal * 14f, pivot = corner) {
        drawPath(trianglePath(corner, size.width * 0.15f), Color(0xFFFF6FA5).copy(alpha = 0.92f))
    }
    drawCircle(
        color = Color.White.copy(alpha = 0.8f),
        radius = size.width * 0.075f,
        center = Offset(size.width * 0.2f, size.height * 0.5f),
        style = Stroke(width = 4f),
    )
}

private fun DrawScope.drawDotGrid() {
    val spacing = size.width * 0.075f
    for (row in 0 until 3) {
        for (column in 0 until 4) {
            val center = Offset(size.width * 0.12f + column * spacing, size.height * 0.1f + row * spacing)
            drawCircle(Color.White.copy(alpha = 0.5f), radius = 3f, center = center)
        }
    }
}

private fun DrawScope.drawZigzag() {
    val path = Path()
    val step = size.width * 0.12f
    val baseline = size.height * 0.38f
    path.moveTo(size.width * 0.08f, baseline)
    for (peak in 1..7) {
        val y = if (peak % 2 == 0) baseline else baseline - size.height * 0.07f
        path.lineTo(size.width * 0.08f + peak * step, y)
    }
    drawPath(
        path = path,
        color = Color(0xFFFFD84D),
        style = Stroke(width = 7f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

private fun trianglePath(center: Offset, radius: Float): Path {
    val path = Path()
    path.moveTo(center.x, center.y - radius)
    path.lineTo(center.x + radius, center.y + radius * 0.8f)
    path.lineTo(center.x - radius, center.y + radius * 0.8f)
    path.close()
    return path
}

private fun DrawScope.drawChrome(reveal: Float) {
    drawSheen()
    val radius = size.width * 0.27f * (0.94f + 0.06f * reveal)
    val center = Offset(size.width * 0.58f, size.height * 0.3f)
    val shine = Brush.radialGradient(
        colors = listOf(Color.White, Color(0xFF9AD4FF), Color(0xFF1C63D6)),
        center = center - Offset(radius * 0.3f, radius * 0.3f),
        radius = radius * 1.7f,
    )
    drawCircle(brush = shine, radius = radius, center = center)
    rotate(degrees = -28f, pivot = center) {
        drawOval(
            color = Color.White.copy(alpha = 0.7f),
            topLeft = Offset(center.x - radius * 0.55f, center.y - radius * 0.85f),
            size = Size(radius * 0.8f, radius * 0.38f),
        )
    }
    drawSmallBubble(Offset(size.width * 0.2f, size.height * 0.2f), size.width * 0.06f)
    drawSmallBubble(Offset(size.width * 0.3f, size.height * 0.46f), size.width * 0.04f)
}

private fun DrawScope.drawSmallBubble(center: Offset, radius: Float) {
    drawCircle(Color.White.copy(alpha = 0.18f), radius, center)
    drawCircle(Color.White.copy(alpha = 0.7f), radius, center, style = Stroke(width = 2f))
}

private fun DrawScope.drawSheen() {
    val path = Path()
    path.moveTo(0f, size.height * 0.7f)
    path.lineTo(size.width, size.height * 0.35f)
    path.lineTo(size.width, size.height * 0.5f)
    path.lineTo(0f, size.height * 0.85f)
    path.close()
    drawPath(path, Color.White.copy(alpha = 0.13f))
}

private fun DrawScope.drawFlat(reveal: Float) {
    val circleCenter = Offset(size.width * 0.28f, size.height * 0.24f)
    drawCircle(Color(0xFFFF8A7A), size.width * 0.14f * (1f + 0.1f * reveal), circleCenter)
    val triangleCenter = Offset(size.width * 0.7f, size.height * 0.24f)
    rotate(degrees = reveal * 16f, pivot = triangleCenter) {
        drawPath(trianglePath(triangleCenter, size.width * 0.13f), Color(0xFF7ED9B5))
    }
    val arcRadius = size.width * 0.17f
    drawArc(
        color = Color(0xFFFFE08A),
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = true,
        topLeft = Offset(size.width * 0.5f - arcRadius, size.height * 0.5f - arcRadius * 0.4f),
        size = Size(arcRadius * 2f, arcRadius * 2f),
    )
    drawPlusSign(Offset(size.width * 0.18f, size.height * 0.46f), size.width * 0.05f)
}

private fun DrawScope.drawPlusSign(center: Offset, arm: Float) {
    val color = Color.White.copy(alpha = 0.85f)
    drawLine(color, center - Offset(arm, 0f), center + Offset(arm, 0f), 7f, StrokeCap.Round)
    drawLine(color, center - Offset(0f, arm), center + Offset(0f, arm), 7f, StrokeCap.Round)
}

private fun DrawScope.drawModern(accent: Color, reveal: Float) {
    val center = Offset(size.width * 0.65f, size.height * 0.3f)
    val glowRadius = size.width * 0.6f * (0.9f + 0.15f * reveal)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(accent.copy(alpha = 0.8f), accent.copy(alpha = 0f)),
            center = center,
            radius = glowRadius,
        ),
        radius = glowRadius,
        center = center,
    )
    for (ring in listOf(0.2f, 0.3f, 0.42f)) {
        drawCircle(Color.White.copy(alpha = 0.22f), size.width * ring, center, style = Stroke(width = 1.5f))
    }
    for (star in listOf(Offset(0.15f, 0.15f), Offset(0.3f, 0.4f), Offset(0.9f, 0.5f), Offset(0.45f, 0.08f))) {
        drawCircle(Color.White.copy(alpha = 0.7f), 2.5f, Offset(size.width * star.x, size.height * star.y))
    }
}
