package dev.letsmoe.drift.era

/** What an era radio starts from; [wireName] is what the core expects. */
enum class EraSeedKind(val wireName: String) {
    Artist("artist"),
    Genre("genre"),
}

/** The genres offered for an era radio, as they are searched for. */
val EraGenres = listOf(
    "Rock", "Pop", "Hip hop", "R&B", "Soul", "Funk", "Disco", "Jazz", "Blues", "Country",
    "Folk", "Reggae", "Electronic", "House", "Punk", "Metal", "Indie", "Classical",
)

private const val ERA_CONTEXT_PREFIX = "era:"
private const val FIRST_GENRE_DECADE = 1950
private const val YEARS_PER_DECADE = 10
private const val CONTEXT_PART_COUNT = 4
private const val TWO_DIGIT_MODULUS = 100
private const val FIRST_FOUR_DIGIT_DECADE = 2000

/** A decade the way people say it: "80s" for 1980, "2000s" for 2000. */
fun eraLabel(decade: Int): String {
    if (decade >= FIRST_FOUR_DIGIT_DECADE) {
        return "${decade}s"
    }
    return "${(decade % TWO_DIGIT_MODULUS).toString().padStart(2, '0')}s"
}

/** What the play button says: "Play 80s Rock". */
fun eraPlayLabel(genre: String, decade: Int): String = "Play ${eraLabel(decade)} $genre"

/** What the play button says while that radio already plays: "Playing 80s Rock". */
fun eraPlayingLabel(genre: String, decade: Int): String = "Playing ${eraLabel(decade)} $genre"

/** The decades a genre radio can be started for: from the 50s to the decade of [currentYear]. */
fun genreDecades(currentYear: Int): List<Int> {
    val lastDecade = currentYear / YEARS_PER_DECADE * YEARS_PER_DECADE
    return (FIRST_GENRE_DECADE..lastDecade step YEARS_PER_DECADE).toList()
}

/** The queue context of a playing era radio, as the core writes it: `era:<decade>:<seed kind>:<seed>`. */
data class EraContext(val decade: Int, val seedKind: String, val seed: String)

/** Reads a queue context; null when it is not an era radio's. */
fun parseEraContext(context: String): EraContext? {
    if (!context.startsWith(ERA_CONTEXT_PREFIX)) {
        return null
    }
    val parts = context.split(':', limit = CONTEXT_PART_COUNT)
    if (parts.size < CONTEXT_PART_COUNT) {
        return null
    }
    val decade = parts[1].toIntOrNull() ?: return null
    return EraContext(decade = decade, seedKind = parts[2], seed = parts[3])
}

/** "Era radio · 80s" for an era radio's queue context, null for any other. */
fun eraContextLabel(context: String): String? {
    val era = parseEraContext(context) ?: return null
    return "Era radio · ${eraLabel(era.decade)}"
}

/** The decade of the era radio the queue plays when it was started from [seed] of [kind]; null otherwise. */
fun playingEraDecade(context: String, kind: EraSeedKind, seed: String): Int? {
    val era = parseEraContext(context) ?: return null
    if (era.seedKind != kind.wireName || era.seed != seed) {
        return null
    }
    return era.decade
}
