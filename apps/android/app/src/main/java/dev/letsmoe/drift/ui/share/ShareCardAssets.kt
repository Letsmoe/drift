package dev.letsmoe.drift.ui.share

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.scale
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.core.model.bestFor
import dev.letsmoe.drift.share.centerCrop
import dev.letsmoe.drift.ui.player.pickSwatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val COVER_PIXELS = 1080
private const val BLUR_SIDE_PIXELS = 24
private const val BLUR_SMOOTHING_SIDE_PIXELS = 96

private const val MIN_SATURATION = 0.35f
private const val MAX_SATURATION = 0.85f

/** The colors a card is made of, taken from its cover. */
data class CardPalette(
    /** A rich mid tone: the solid style and the middle of the gradient. */
    val accent: Color,
    /** A very dark tone for the end of the gradient and the scrim. */
    val deep: Color,
    /** A lighter tone for the start of the gradient. */
    val bright: Color,
    /** A pale tint for the light card. */
    val pale: Color,
)

val DefaultCardPalette = CardPalette(
    accent = Color(0xFF2B2B33),
    deep = Color(0xFF141416),
    bright = Color(0xFF45454F),
    pale = Color(0xFFF1F1F4),
)

/** The cover of a track as the card needs it. A null [cover] means the cover could not be loaded. */
class ShareCardAssets(
    val cover: ImageBitmap?,
    val blurredCover: ImageBitmap?,
    val palette: CardPalette,
)

val EmptyShareCardAssets = ShareCardAssets(cover = null, blurredCover = null, palette = DefaultCardPalette)

/** Loads the largest cover of [track], with its blurred copy and palette; empty assets when that fails. */
suspend fun loadShareCardAssets(context: Context, track: Track): ShareCardAssets {
    val url = track.thumbnails.bestFor(COVER_PIXELS)?.url
    if (url == null) {
        return EmptyShareCardAssets
    }
    val request = ImageRequest.Builder(context)
        .data(url)
        .allowHardware(false)
        .size(COVER_PIXELS)
        .build()
    val result = SingletonImageLoader.get(context).execute(request)
    if (result !is SuccessResult) {
        return EmptyShareCardAssets
    }
    return withContext(Dispatchers.Default) {
        val bitmap = squareOf(result.image.toBitmap())
        ShareCardAssets(
            cover = bitmap.asImageBitmap(),
            blurredCover = blurred(bitmap).asImageBitmap(),
            palette = cardPaletteFrom(Palette.from(bitmap).generate()),
        )
    }
}

private fun squareOf(bitmap: Bitmap): Bitmap {
    val region = centerCrop(bitmap.width, bitmap.height, 1f)
    if (region.width == bitmap.width && region.height == bitmap.height) {
        return bitmap.copy(Bitmap.Config.ARGB_8888, false)
    }
    return Bitmap.createBitmap(bitmap, region.left, region.top, region.width, region.height)
}

// Scaling down and up again with filtering smears the cover into soft color fields, with no render effect needed.
private fun blurred(square: Bitmap): Bitmap {
    val tiny = square.scale(BLUR_SIDE_PIXELS, BLUR_SIDE_PIXELS)
    return tiny.scale(BLUR_SMOOTHING_SIDE_PIXELS, BLUR_SMOOTHING_SIDE_PIXELS)
}

/** Dark, mid and bright tones of the cover's main color, and a pale tint of it. */
internal fun cardPaletteFrom(palette: Palette): CardPalette {
    val swatch = pickSwatch(palette)
    if (swatch == null) {
        return DefaultCardPalette
    }
    val hue = swatch.hsl[0]
    val saturation = swatch.hsl[1].coerceIn(MIN_SATURATION, MAX_SATURATION)
    return CardPalette(
        accent = Color.hsl(hue, saturation, 0.36f),
        deep = Color.hsl(hue, saturation * 0.8f, 0.1f),
        bright = Color.hsl(hue, saturation, 0.5f),
        pale = Color.hsl(hue, (saturation * 0.7f).coerceAtMost(0.5f), 0.94f),
    )
}
