package dev.letsmoe.drift.ui.share

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import dev.letsmoe.drift.share.CardFormat

private const val MEASURER_CACHE_SIZE = 16

/** A text measurer whose sizes are pixels of the card design, whatever the screen density is. */
internal fun cardTextMeasurer(fontFamilyResolver: FontFamily.Resolver): TextMeasurer =
    TextMeasurer(
        defaultFontFamilyResolver = fontFamilyResolver,
        defaultDensity = Density(1f),
        defaultLayoutDirection = LayoutDirection.Ltr,
        cacheSize = MEASURER_CACHE_SIZE,
    )

/**
 * Draws the card into a bitmap of the format's own pixel size (1080 by 1920 or 1080 by 1080) with
 * the same drawing code as the preview, without any view or window. Call it off the main thread.
 */
fun renderShareCard(
    spec: ShareCardSpec,
    format: CardFormat,
    fontFamilyResolver: FontFamily.Resolver,
): Bitmap {
    val image = ImageBitmap(format.width, format.height)
    val layout = layoutShareCard(cardTextMeasurer(fontFamilyResolver), spec, format.height.toFloat())
    val lineAlphas = List(spec.lines.size) { 1f }
    CanvasDrawScope().draw(
        density = Density(1f),
        layoutDirection = LayoutDirection.Ltr,
        canvas = Canvas(image),
        size = Size(format.width.toFloat(), format.height.toFloat()),
    ) {
        drawShareCard(layout, spec, lineAlphas)
    }
    return image.asAndroidBitmap()
}
