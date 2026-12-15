package dev.letsmoe.drift.home

/** A one-time hint on Home. The declaration order is the order they are shown in. */
enum class CoachMark(val id: String, val text: String) {
    Steer("steer", "Steer bends Home toward new or familiar, calm or energetic."),
    Discover("discover", "Discover plays 30 second previews. Swipe to find your next song."),
    Jam("jam", "A jam lets friends in the room add songs to one queue."),
}

/**
 * The hint to show now: the first one in order that has not been seen and whose target is on
 * screen ([available]); null when there is none. Only one is ever returned, so two never overlap.
 */
fun nextCoachMark(seenIds: Set<String>, available: Set<CoachMark>): CoachMark? {
    for (mark in CoachMark.entries) {
        if (mark.id !in seenIds && mark in available) {
            return mark
        }
    }
    return null
}

private const val SEPARATOR = ","

/** The seen hints as one stored string. */
fun encodeSeenCoachMarks(seenIds: Set<String>): String = seenIds.sorted().joinToString(SEPARATOR)

fun decodeSeenCoachMarks(stored: String?): Set<String> {
    if (stored.isNullOrBlank()) {
        return emptySet()
    }
    return stored.split(SEPARATOR).filter { id -> id.isNotBlank() }.toSet()
}
