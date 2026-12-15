package dev.letsmoe.drift.ui.share

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import dev.letsmoe.drift.share.centerCrop

private const val COVER_RADIUS = 40f
private const val LYRIC_RISE_PIXELS = 36f
private val darkInk = Color(0xFF16161A)

private class CardInk(val primary: Color, val secondary: Color)

private fun inkFor(style: ShareCardStyle): CardInk {
    if (style == ShareCardStyle.Light) {
        return CardInk(primary = darkInk, secondary = darkInk.copy(alpha = 0.62f))
    }
    return CardInk(primary = Color.White, secondary = Color.White.copy(alpha = 0.72f))
}

/**
 * Draws [layout] in the 1080 pixel wide design space, so the same code makes the on-screen preview
 * (scaled down) and the shared image. [lineAlphas] fades the lyric lines in one by one.
 */
internal fun DrawScope.drawShareCard(layout: ShareCardLayout, spec: ShareCardSpec, lineAlphas: List<Float>) {
    val ink = inkFor(spec.style)
    drawBackground(spec, layout.size)
    drawCover(layout.coverRect, spec)
    layout.lyrics.forEachIndexed { index, placed ->
        drawLyricLine(placed, ink.primary, lineAlphas.getOrElse(index) { 1f })
    }
    drawText(layout.title.layout, ink.primary, layout.title.topLeft)
    layout.artists?.let { artists -> drawText(artists.layout, ink.secondary, artists.topLeft) }
    drawText(layout.wordmark.layout, ink.secondary, layout.wordmark.topLeft)
}

private fun DrawScope.drawLyricLine(placed: PlacedText, color: Color, alpha: Float) {
    if (alpha <= 0f) {
        return
    }
    translate(top = (1f - alpha) * LYRIC_RISE_PIXELS) {
        drawText(placed.layout, color, placed.topLeft, alpha = alpha)
    }
}

private fun DrawScope.drawBackground(spec: ShareCardSpec, size: Size) {
    val palette = spec.assets.palette
    when (spec.style) {
        ShareCardStyle.BlurredCover -> drawBlurredBackground(spec.assets, size)
        ShareCardStyle.Gradient -> drawRect(
            Brush.linearGradient(
                colors = listOf(palette.bright, palette.accent, palette.deep),
                start = Offset.Zero,
                end = Offset(size.width * 0.6f, size.height),
            ),
            size = size,
        )
        ShareCardStyle.Solid -> drawRect(palette.accent, size = size)
        ShareCardStyle.Light -> drawRect(
            Brush.verticalGradient(listOf(palette.pale, Color.White), endY = size.height),
            size = size,
        )
    }
}

// The blurred cover fills the card, darkened so the white type stays readable on any cover.
private fun DrawScope.drawBlurredBackground(assets: ShareCardAssets, size: Size) {
    val blurred = assets.blurredCover
    if (blurred == null) {
        drawRect(assets.palette.accent, size = size)
    } else {
        drawFilling(blurred, size)
    }
    drawRect(assets.palette.deep.copy(alpha = 0.5f), size = size)
    drawRect(
        Brush.verticalGradient(listOf(Color.Transparent, assets.palette.deep.copy(alpha = 0.6f)), startY = size.height * 0.45f, endY = size.height),
        size = size,
    )
}

private fun DrawScope.drawFilling(image: ImageBitmap, size: Size) {
    val region = centerCrop(image.width, image.height, size.width / size.height)
    drawImage(
        image = image,
        srcOffset = IntOffset(region.left, region.top),
        srcSize = IntSize(region.width, region.height),
        dstSize = IntSize(size.width.toInt(), size.height.toInt()),
        filterQuality = FilterQuality.High,
    )
}

private fun DrawScope.drawCover(rect: Rect, spec: ShareCardSpec) {
    drawCoverShadow(rect, spec.style)
    val shape = Path().apply { addRoundRect(RoundRect(rect, CornerRadius(COVER_RADIUS))) }
    val cover = spec.assets.cover
    clipPath(shape) {
        if (cover == null) {
            drawRect(
                Brush.linearGradient(listOf(spec.assets.palette.bright, spec.assets.palette.deep), rect.topLeft, rect.bottomRight),
                topLeft = rect.topLeft,
                size = rect.size,
            )
            return@clipPath
        }
        drawImage(
            image = cover,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(cover.width, cover.height),
            dstOffset = IntOffset(rect.left.toInt(), rect.top.toInt()),
            dstSize = IntSize(rect.width.toInt(), rect.height.toInt()),
            filterQuality = FilterQuality.High,
        )
    }
}

// A soft shadow from a few stacked, growing rounded rectangles.
private fun DrawScope.drawCoverShadow(rect: Rect, style: ShareCardStyle) {
    var strength = 0.3f
    if (style == ShareCardStyle.Light) {
        strength = 0.16f
    }
    for (layer in 1..6) {
        val spread = layer * 9f
        drawRoundRect(
            color = Color.Black.copy(alpha = strength / (layer + 1)),
            topLeft = Offset(rect.left - spread, rect.top - spread + 36f),
            size = Size(rect.width + 2 * spread, rect.height + 2 * spread),
            cornerRadius = CornerRadius(COVER_RADIUS + spread),
        )
    }
}
