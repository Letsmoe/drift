package dev.letsmoe.drift.era

/** How a decade is drawn: each one has its own shapes, colours and type. */
enum class EraLook {
    Diner,
    Psychedelic,
    Disco,
    Synthwave,
    Grunge,
    Chrome,
    Flat,
    Modern,
}

/**
 * The colours and mood of one decade. [top] fades into [bottom] on the decade's card, [accent] is
 * the colour of the play button and of the page's glow. All colours are opaque ARGB.
 */
data class EraPalette(
    val look: EraLook,
    val top: Long,
    val bottom: Long,
    val accent: Long,
    val tagline: String,
)

private const val YEARS_PER_DECADE = 10
private const val FIRST_DECADE = 1950
private const val OPAQUE = 0xFF000000
private const val CHANNEL_MAX = 255
private const val CHANNEL_MASK = 0xFFL
private const val RED_SHIFT = 16
private const val GREEN_SHIFT = 8
private const val RED_WEIGHT = 0.2126f
private const val GREEN_WEIGHT = 0.7152f
private const val BLUE_WEIGHT = 0.0722f
private const val LIGHT_BACKGROUND_LUMINANCE = 0.55f
private const val HUE_SECTOR_DEGREES = 60f
private const val HUE_DEGREES = 360f

/** Dark ink for light backgrounds. */
const val ERA_DARK_INK: Long = 0xFF141416

/** White ink for dark backgrounds. */
const val ERA_LIGHT_INK: Long = 0xFFFFFFFF

private val EraPalettes = mapOf(
    1950 to EraPalette(EraLook.Diner, 0xFFF7B6C8, 0xFF7FD6C6, 0xFFFF8FAB, "Diners and doo-wop"),
    1960 to EraPalette(EraLook.Psychedelic, 0xFFFF6A3D, 0xFF8E2DE2, 0xFFFFB400, "Flower power"),
    1970 to EraPalette(EraLook.Disco, 0xFFD9822B, 0xFF5A2E14, 0xFFF0A030, "Disco and soul"),
    1980 to EraPalette(EraLook.Synthwave, 0xFFFF2E93, 0xFF2B0A5E, 0xFF22D3EE, "Synths and neon"),
    1990 to EraPalette(EraLook.Grunge, 0xFF1FA8A0, 0xFF5B2A86, 0xFF2DD4BF, "Grunge and hip hop"),
    2000 to EraPalette(EraLook.Chrome, 0xFF6EC1FF, 0xFF0B4DBB, 0xFF4DA3FF, "Pop and chrome"),
    2010 to EraPalette(EraLook.Flat, 0xFFFFC8B8, 0xFFB8C6F5, 0xFFFF9E8A, "Indie and EDM"),
    2020 to EraPalette(EraLook.Modern, 0xFF3A2A8F, 0xFF0A0B1E, 0xFF8B7CFF, "Bedroom pop"),
)

/**
 * The palette of [decade] (any year of it works). Decades before the 50s look like the 50s and
 * the ones after the 2020s look like the 2020s.
 */
fun eraPalette(decade: Int): EraPalette {
    val decadeStart = decade / YEARS_PER_DECADE * YEARS_PER_DECADE
    val knownDecade = decadeStart.coerceIn(FIRST_DECADE, EraPalettes.keys.max())
    return EraPalettes.getValue(knownDecade)
}

/** [first] mixed with [second]; [fraction] 0 is all [first] and 1 all [second]. Opaque ARGB in and out. */
fun blendColors(first: Long, second: Long, fraction: Float): Long {
    val mix = fraction.coerceIn(0f, 1f)
    val red = mixChannel(first, second, RED_SHIFT, mix)
    val green = mixChannel(first, second, GREEN_SHIFT, mix)
    val blue = mixChannel(first, second, 0, mix)
    return OPAQUE or (red.toLong() shl RED_SHIFT) or (green.toLong() shl GREEN_SHIFT) or blue.toLong()
}

private fun mixChannel(first: Long, second: Long, shift: Int, mix: Float): Int {
    val from = ((first shr shift) and CHANNEL_MASK).toFloat()
    val to = ((second shr shift) and CHANNEL_MASK).toFloat()
    return (from + (to - from) * mix).toInt().coerceIn(0, CHANNEL_MAX)
}

/** The ink to write on [background]: dark on light colours, white on dark ones. */
fun readableInk(background: Long): Long {
    val red = ((background shr RED_SHIFT) and CHANNEL_MASK) / CHANNEL_MAX.toFloat()
    val green = ((background shr GREEN_SHIFT) and CHANNEL_MASK) / CHANNEL_MAX.toFloat()
    val blue = (background and CHANNEL_MASK) / CHANNEL_MAX.toFloat()
    val luminance = RED_WEIGHT * red + GREEN_WEIGHT * green + BLUE_WEIGHT * blue
    if (luminance > LIGHT_BACKGROUND_LUMINANCE) {
        return ERA_DARK_INK
    }
    return ERA_LIGHT_INK
}

/** An opaque ARGB colour from [hue] in degrees, [saturation] and [value] in 0 to 1. */
fun hsvColor(hue: Float, saturation: Float, value: Float): Long {
    val wrappedHue = ((hue % HUE_DEGREES) + HUE_DEGREES) % HUE_DEGREES
    val sector = wrappedHue / HUE_SECTOR_DEGREES
    val chroma = value * saturation
    val second = chroma * (1f - kotlin.math.abs(sector % 2f - 1f))
    val floor = value - chroma
    val channels = when (sector.toInt()) {
        0 -> floatArrayOf(chroma, second, 0f)
        1 -> floatArrayOf(second, chroma, 0f)
        2 -> floatArrayOf(0f, chroma, second)
        3 -> floatArrayOf(0f, second, chroma)
        4 -> floatArrayOf(second, 0f, chroma)
        else -> floatArrayOf(chroma, 0f, second)
    }
    val red = ((channels[0] + floor) * CHANNEL_MAX).toInt()
    val green = ((channels[1] + floor) * CHANNEL_MAX).toInt()
    val blue = ((channels[2] + floor) * CHANNEL_MAX).toInt()
    return OPAQUE or (red.toLong() shl RED_SHIFT) or (green.toLong() shl GREEN_SHIFT) or blue.toLong()
}
