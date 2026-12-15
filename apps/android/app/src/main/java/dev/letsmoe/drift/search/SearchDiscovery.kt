package dev.letsmoe.drift.search

/** The pure part of the empty search page: which ways to search it advertises. */

/** Lines the lyrics hint cycles through, to show what a remembered line looks like. */
val LyricHintExamples = listOf(
    "is this the real life",
    "never gonna give you up",
    "hello from the other side",
    "we will we will rock you",
)

/** Mood chips make no sense when searching podcasts, or songs to add to a jam. */
fun offersVibeExamples(podcasts: Boolean, addsToJam: Boolean): Boolean {
    return !podcasts && !addsToJam
}

/** Podcasts have no lyrics; a jam search still finds songs by a remembered line. */
fun offersLyricsHint(podcasts: Boolean): Boolean {
    return !podcasts
}

/** The example at [index], wrapping around, so a ticking counter can drive the cycle. */
fun lyricHintExampleAt(index: Int): String {
    val wrapped = Math.floorMod(index, LyricHintExamples.size)
    return LyricHintExamples[wrapped]
}

/** What the hint says under its title. */
fun lyricHintDescription(): String {
    return "Type a line you remember from a song and choose \"Search lyrics for\"."
}
