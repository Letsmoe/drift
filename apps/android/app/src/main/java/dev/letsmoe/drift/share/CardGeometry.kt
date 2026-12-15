package dev.letsmoe.drift.share

/** The part of an image that stays visible when it fills a box of another shape. */
data class CropRegion(val left: Int, val top: Int, val width: Int, val height: Int)

/** The centered region of an [imageWidth] by [imageHeight] image whose width over height is [targetAspect]. */
fun centerCrop(imageWidth: Int, imageHeight: Int, targetAspect: Float): CropRegion {
    val imageAspect = imageWidth.toFloat() / imageHeight.toFloat()
    if (imageAspect > targetAspect) {
        val croppedWidth = (imageHeight * targetAspect).toInt().coerceIn(1, imageWidth)
        return CropRegion((imageWidth - croppedWidth) / 2, 0, croppedWidth, imageHeight)
    }
    val croppedHeight = (imageWidth / targetAspect).toInt().coerceIn(1, imageHeight)
    return CropRegion(0, (imageHeight - croppedHeight) / 2, imageWidth, croppedHeight)
}

/** The format whose proportions a box of [width] by [height] is closer to. */
fun formatForBox(width: Float, height: Float): CardFormat {
    val storyAspect = CardFormat.Story.width.toFloat() / CardFormat.Story.height
    val boxAspect = width / height
    val midpoint = (storyAspect + 1f) / 2f
    if (boxAspect < midpoint) {
        return CardFormat.Story
    }
    return CardFormat.Square
}

private const val REVEAL_OVERLAP_LINES = 1.5f

/**
 * How visible line [lineIndex] of [lineCount] is while the whole text is [progress] revealed
 * (0 to 1): the lines come in one after the other, each fading in while the previous one finishes.
 */
fun lineReveal(lineIndex: Int, lineCount: Int, progress: Float): Float {
    if (lineCount <= 0) {
        return 0f
    }
    val position = progress.coerceIn(0f, 1f) * (lineCount - 1 + REVEAL_OVERLAP_LINES)
    return (position - lineIndex).coerceIn(0f, 1f)
}
