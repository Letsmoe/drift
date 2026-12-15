package dev.letsmoe.drift.era

/** The two colours of a genre tile: [top] fades into [bottom]. Opaque ARGB. */
data class EraTileColors(val top: Long, val bottom: Long)

private const val HUE_DEGREES = 360f
private const val BOTTOM_HUE_SHIFT = 24f
private const val TOP_SATURATION = 0.62f
private const val TOP_VALUE = 0.88f
private const val BOTTOM_SATURATION = 0.78f
private const val BOTTOM_VALUE = 0.55f
private const val DECADE_TINT = 0.4f

/** The hue, in degrees, of [genre]'s tile: the genres share the colour wheel evenly. */
fun genreHue(genre: String): Float {
    val index = EraGenres.indexOf(genre)
    if (index < 0) {
        return 0f
    }
    return index * HUE_DEGREES / EraGenres.size
}

/**
 * The colours of [genre]'s tile while [palette]'s decade is chosen: the genre keeps its own hue,
 * and every tile leans toward the decade so the grid reads as one era.
 */
fun genreTileColors(genre: String, palette: EraPalette): EraTileColors {
    val hue = genreHue(genre)
    val ownTop = hsvColor(hue, TOP_SATURATION, TOP_VALUE)
    val ownBottom = hsvColor(hue + BOTTOM_HUE_SHIFT, BOTTOM_SATURATION, BOTTOM_VALUE)
    return EraTileColors(
        top = blendColors(ownTop, palette.top, DECADE_TINT),
        bottom = blendColors(ownBottom, palette.bottom, DECADE_TINT),
    )
}
