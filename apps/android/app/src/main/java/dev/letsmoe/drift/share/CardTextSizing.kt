package dev.letsmoe.drift.share

/** The two shapes a card can take: a 9:16 story, or a square for chats. */
enum class CardFormat(val width: Int, val height: Int) {
    Story(1080, 1920),
    Square(1080, 1080),
}

private const val SQUARE_TEXT_SCALE = 0.8f
private const val MINIMUM_FONT_SIZE = 40

// Upper bound of the total character count of the chosen lines, and the type size for it.
private val sizeBuckets = listOf(
    30 to 104,
    60 to 88,
    100 to 74,
    150 to 62,
)
private const val LONGEST_TEXT_FONT_SIZE = 52

/**
 * The size, in pixels of the 1080 pixel wide card, for the lyric lines: a short line is set big,
 * four long ones small enough to still fit. Squares have less height, so their type is smaller.
 */
fun lyricFontSize(lines: List<String>, format: CardFormat): Int {
    val characterCount = lines.sumOf { line -> line.length }
    var size = LONGEST_TEXT_FONT_SIZE
    for ((limit, bucketSize) in sizeBuckets) {
        if (characterCount <= limit) {
            size = bucketSize
            break
        }
    }
    if (format == CardFormat.Square) {
        size = (size * SQUARE_TEXT_SCALE).toInt()
    }
    return size.coerceAtLeast(MINIMUM_FONT_SIZE)
}

/** One step down in type size, used when the laid out lines are still too tall for their room. */
fun smallerFontSize(size: Int): Int = (size * 0.9f).toInt().coerceAtLeast(MINIMUM_FONT_SIZE)
