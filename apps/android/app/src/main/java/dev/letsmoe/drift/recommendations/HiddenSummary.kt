package dev.letsmoe.drift.recommendations

import dev.letsmoe.drift.core.model.HiddenItems

/** The line under "Hidden" in Settings: what is hidden, e.g. "2 songs and 1 artist". */
fun describeHidden(items: HiddenItems): String {
    val songCount = items.songs.size
    val artistCount = items.artists.size
    if (songCount == 0 && artistCount == 0) {
        return "Nothing hidden"
    }
    if (artistCount == 0) {
        return countOf(songCount, "song")
    }
    if (songCount == 0) {
        return countOf(artistCount, "artist")
    }
    return "${countOf(songCount, "song")} and ${countOf(artistCount, "artist")}"
}

private fun countOf(count: Int, noun: String): String {
    if (count == 1) {
        return "1 $noun"
    }
    return "$count ${noun}s"
}
