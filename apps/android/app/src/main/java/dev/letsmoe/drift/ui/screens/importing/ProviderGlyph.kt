package dev.letsmoe.drift.ui.screens.importing

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private const val TILE_CORNER_FRACTION = 0.28f
private const val GLYPH_FRACTION = 0.58f

/** A rounded tile in the provider's colours with its glyph drawn in white; no brand artwork, only shapes. */
@Composable
fun ProviderTile(provider: ImportProvider, size: Dp, modifier: Modifier = Modifier) {
    val brand = brandOf(provider)
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * TILE_CORNER_FRACTION))
            .background(Brush.linearGradient(listOf(brand.tileTop, brand.deep))),
        contentAlignment = Alignment.Center,
    ) {
        ProviderGlyph(provider = provider, size = size * GLYPH_FRACTION)
    }
}

@Composable
fun ProviderGlyph(provider: ImportProvider, size: Dp, modifier: Modifier = Modifier, tint: Color = Color.White) {
    Canvas(modifier = modifier.size(size)) {
        when (provider) {
            ImportProvider.YouTubeMusic -> drawPlayRing(tint)
            ImportProvider.Spotify -> drawWaves(tint)
            ImportProvider.AppleMusic -> drawNote(tint)
            ImportProvider.Deezer -> drawBars(tint)
            ImportProvider.LastFm -> drawRecord(tint)
        }
    }
}

private fun DrawScope.drawPlayRing(tint: Color) {
    val stroke = size.minDimension * 0.09f
    drawCircle(tint, radius = (size.minDimension - stroke) / 2f, style = Stroke(stroke))
    val triangle = Path().apply {
        moveTo(size.width * 0.42f, size.height * 0.33f)
        lineTo(size.width * 0.70f, size.height * 0.5f)
        lineTo(size.width * 0.42f, size.height * 0.67f)
        close()
    }
    drawPath(triangle, tint)
}

private fun DrawScope.drawWaves(tint: Color) {
    val stroke = Stroke(width = size.height * 0.09f, cap = StrokeCap.Round)
    repeat(3) { index ->
        val inset = size.width * 0.06f * index
        val baseline = size.height * (0.28f + 0.2f * index)
        val wave = Path().apply {
            moveTo(size.width * 0.08f + inset, baseline + size.height * 0.05f)
            quadraticTo(size.width * 0.5f, baseline - size.height * 0.16f, size.width * 0.92f - inset, baseline + size.height * 0.05f)
        }
        drawPath(wave, tint, style = stroke)
    }
}

private fun DrawScope.drawNote(tint: Color) {
    val headRadius = size.width * 0.14f
    val stem = Stroke(width = size.width * 0.09f, cap = StrokeCap.Round)
    listOf(0.28f, 0.74f).forEach { centerX ->
        drawOval(
            tint,
            topLeft = Offset(size.width * centerX - headRadius, size.height * 0.72f),
            size = Size(headRadius * 2f, headRadius * 1.6f),
        )
        drawLine(
            tint,
            start = Offset(size.width * centerX + headRadius * 0.85f, size.height * 0.8f),
            end = Offset(size.width * centerX + headRadius * 0.85f, size.height * 0.2f),
            strokeWidth = stem.width,
            cap = StrokeCap.Round,
        )
    }
    drawLine(
        tint,
        start = Offset(size.width * 0.28f + headRadius * 0.85f, size.height * 0.2f),
        end = Offset(size.width * 0.74f + headRadius * 0.85f, size.height * 0.12f),
        strokeWidth = size.width * 0.15f,
        cap = StrokeCap.Round,
    )
}

private fun DrawScope.drawBars(tint: Color) {
    val heights = listOf(0.35f, 0.55f, 0.8f, 0.55f, 0.7f)
    val barWidth = size.width * 0.13f
    val gap = (size.width - barWidth * heights.size) / (heights.size - 1)
    heights.forEachIndexed { index, fraction ->
        val barHeight = size.height * fraction
        drawRoundRect(
            tint,
            topLeft = Offset(index * (barWidth + gap), size.height - barHeight),
            size = Size(barWidth, barHeight),
            cornerRadius = CornerRadius(barWidth / 2f),
        )
    }
}

private fun DrawScope.drawRecord(tint: Color) {
    val center = Offset(size.width / 2f, size.height / 2f)
    val stroke = size.minDimension * 0.08f
    drawCircle(tint, radius = size.minDimension / 2f - stroke / 2f, style = Stroke(stroke))
    drawCircle(tint.copy(alpha = 0.6f), radius = size.minDimension * 0.26f, style = Stroke(stroke * 0.6f))
    drawCircle(tint, radius = size.minDimension * 0.09f, center = center)
}
