package dev.letsmoe.drift.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min

private const val ACCENT_LIGHTNESS = 0.74f
private const val ACCENT_MIN_SATURATION = 0.25f
private const val ACCENT_MAX_SATURATION = 0.6f

// Below this a cover is grey for practical purposes and its hue would only be noise.
private const val GREY_SATURATION = 0.12f

/**
 * A soft, light version of a cover swatch for playback state (progress, the playing title, indicators).
 * Lightness is pinned so the colour stays readable on the dark surfaces, and greyish covers get the
 * calm fallback instead of a random tint.
 */
fun softAccentOf(hue: Float, saturation: Float): Color {
    if (saturation < GREY_SATURATION) {
        return SoftAccent
    }
    val softSaturation = saturation.coerceIn(ACCENT_MIN_SATURATION, ACCENT_MAX_SATURATION)
    return Color.hsl(hue, softSaturation, ACCENT_LIGHTNESS)
}

/** WCAG contrast ratio between two opaque colours, 1 (equal) to 21 (black on white). */
fun contrastRatio(first: Color, second: Color): Float {
    val lighter = max(first.luminance(), second.luminance())
    val darker = min(first.luminance(), second.luminance())
    return (lighter + 0.05f) / (darker + 0.05f)
}
