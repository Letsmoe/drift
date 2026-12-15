package dev.letsmoe.drift.vibe

import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.Shelf
import kotlin.math.abs

/** The phrases the search screen suggests; each one means something to the core's vocabulary. */
val VibeExamples = listOf(
    "rainy sunday",
    "late night drive",
    "focus",
    "sunny morning",
    "workout",
    "cozy autumn",
    "80s party",
    "dinner with friends",
)

/** A header gradient: [top] fades into [bottom], both opaque ARGB colours. */
data class VibeColors(val top: Long, val bottom: Long)

/** The colours of one theme the core names: the upper one and the one it settles into. */
private val ThemeColors = mapOf(
    "rain" to VibeColors(0xFF3B5A78, 0xFF2A3F55),
    "sun" to VibeColors(0xFFE8A33D, 0xFFD9632B),
    "night" to VibeColors(0xFF2B2A66, 0xFF14143A),
    "morning" to VibeColors(0xFFF2B36B, 0xFFE58B6A),
    "sunset" to VibeColors(0xFFD9604A, 0xFF7A3B6B),
    "winter" to VibeColors(0xFF8FB8D6, 0xFF4F7FA6),
    "autumn" to VibeColors(0xFFB5652B, 0xFF7A3B1C),
    "calm" to VibeColors(0xFF4B8F8B, 0xFF2D5C6B),
    "sad" to VibeColors(0xFF4A5A8A, 0xFF2B3050),
    "happy" to VibeColors(0xFFF2C94C, 0xFFEE8F3E),
    "dream" to VibeColors(0xFF8E6BC9, 0xFF5B7BD1),
    "anger" to VibeColors(0xFFC0392B, 0xFF6B1B1B),
    "workout" to VibeColors(0xFFE2552B, 0xFFC02A4A),
    "party" to VibeColors(0xFFD6389A, 0xFF7B3BD1),
    "focus" to VibeColors(0xFF3D7F6A, 0xFF2B4F6B),
    "love" to VibeColors(0xFFD14A7A, 0xFF8A2F5A),
    "drive" to VibeColors(0xFF2E7DAF, 0xFFB5476B),
    "nostalgia" to VibeColors(0xFFB58A4A, 0xFF7A5A8A),
)

private const val FALLBACK_TOP_SATURATION = 0.55f
private const val FALLBACK_TOP_VALUE = 0.62f
private const val FALLBACK_BOTTOM_SATURATION = 0.6f
private const val FALLBACK_BOTTOM_VALUE = 0.45f
private const val FALLBACK_HUE_SHIFT = 40f
private const val HUE_DEGREES = 360
private const val OPAQUE = 0xFF000000
private const val CHANNEL_MAX = 255
private const val HUE_SECTOR_DEGREES = 60f

/**
 * The colours of a vibe: a rain vibe is blue-grey, a sunny one warm. With two themes the first
 * gives the top and the second the bottom ("rainy sunday" is rain over calm); with one the theme's
 * own pair; with none a pair of one hue drawn from the [phrase], so every phrase looks like itself.
 */
fun vibeColors(themes: List<String>, phrase: String): VibeColors {
    val first = ThemeColors[themes.firstOrNull()]
    if (first == null) {
        return fallbackColors(phrase)
    }
    val second = ThemeColors[themes.getOrNull(1)]
    if (second == null) {
        return first
    }
    return VibeColors(top = first.top, bottom = second.top)
}

private fun fallbackColors(phrase: String): VibeColors {
    val hue = abs(phrase.trim().lowercase().hashCode()) % HUE_DEGREES
    return VibeColors(
        top = hsvToArgb(hue.toFloat(), FALLBACK_TOP_SATURATION, FALLBACK_TOP_VALUE),
        bottom = hsvToArgb((hue + FALLBACK_HUE_SHIFT) % HUE_DEGREES, FALLBACK_BOTTOM_SATURATION, FALLBACK_BOTTOM_VALUE),
    )
}

/** An opaque ARGB colour from hue (degrees), saturation and value (both 0 to 1). */
internal fun hsvToArgb(hue: Float, saturation: Float, value: Float): Long {
    val chroma = value * saturation
    val sector = hue / HUE_SECTOR_DEGREES
    val second = chroma * (1 - abs(sector % 2 - 1))
    val offset = value - chroma
    val (red, green, blue) = when (sector.toInt()) {
        0 -> Triple(chroma, second, 0f)
        1 -> Triple(second, chroma, 0f)
        2 -> Triple(0f, chroma, second)
        3 -> Triple(0f, second, chroma)
        4 -> Triple(second, 0f, chroma)
        else -> Triple(chroma, 0f, second)
    }
    return OPAQUE or
        (channel(red + offset) shl 16) or
        (channel(green + offset) shl 8) or
        channel(blue + offset)
}

private fun channel(unit: Float): Long = (unit * CHANNEL_MAX).toInt().coerceIn(0, CHANNEL_MAX).toLong()

private const val MAX_PHRASE_WORDS = 8

/** The kinds of result whose title is a name someone might type. */
private val NamedKinds = setOf(ItemKind.Song, ItemKind.Album, ItemKind.Artist, ItemKind.Playlist)

/**
 * Whether search offers "Make a mix" for [query]: the core knows at least one of its words
 * ([knownWordCount], from its reading of the phrase) and it is short enough to be a mood, not a
 * sentence.
 */
fun offersVibeMix(query: String, knownWordCount: Int): Boolean {
    if (knownWordCount <= 0) {
        return false
    }
    val words = wordsOf(query)
    return words.isNotEmpty() && words.size <= MAX_PHRASE_WORDS
}

/**
 * Whether [query] is plainly an artist, an album, a song or a playlist: its words are exactly the
 * title of one of the first results. Then the person typed a name, whatever mood it also names
 * ("Rain" by a band), and search does not push a mix.
 */
fun isClearSearchMatch(query: String, shelves: List<Shelf>): Boolean {
    val wanted = wordsOf(query)
    if (wanted.isEmpty()) {
        return false
    }
    for (shelf in shelves) {
        for (item in shelf.items) {
            if (item.kind in NamedKinds && wordsOf(item.title) == wanted) {
                return true
            }
        }
    }
    return false
}

/** Lower-case letters and digits of a text, in order: what two spellings of one name share. */
private fun wordsOf(text: String): List<String> {
    val words = mutableListOf<String>()
    val current = StringBuilder()
    for (character in text) {
        if (character.isLetterOrDigit()) {
            current.append(character.lowercaseChar())
            continue
        }
        if (current.isNotEmpty()) {
            words.add(current.toString())
            current.clear()
        }
    }
    if (current.isNotEmpty()) {
        words.add(current.toString())
    }
    return words
}

private const val VIBE_CONTEXT_PREFIX = "vibe:"

/** The queue context of a vibe mix, as the core writes it: `vibe:<phrase in lower case>`. */
fun vibeContext(phrase: String): String = VIBE_CONTEXT_PREFIX + phrase.trim().split(Regex("\\s+")).joinToString(" ").lowercase()

/** "Vibe mix · Rainy Sunday" for a vibe mix's queue context, null for any other. */
fun vibeContextLabel(context: String): String? {
    if (!context.startsWith(VIBE_CONTEXT_PREFIX)) {
        return null
    }
    val phrase = context.removePrefix(VIBE_CONTEXT_PREFIX)
    if (phrase.isBlank()) {
        return null
    }
    return "Vibe mix · ${vibeTitle(phrase)}"
}

/** The mix's name before the core has named it: every word capitalised, "late night" as "Late Night". */
fun vibeTitle(phrase: String): String =
    phrase.trim().split(Regex("\\s+")).filter { word -> word.isNotEmpty() }.joinToString(" ") { word ->
        word.replaceFirstChar { first -> first.uppercaseChar() }
    }

private const val ENTER_STAGGER_MS = 35
private const val MAX_ENTER_DELAY_MS = 420

/** How long the song at [index] waits before it appears; the later ones share the longest wait. */
fun trackEnterDelayMillis(index: Int): Long = minOf(index * ENTER_STAGGER_MS, MAX_ENTER_DELAY_MS).toLong()
