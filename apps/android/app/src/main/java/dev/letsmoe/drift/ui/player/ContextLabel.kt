package dev.letsmoe.drift.ui.player

import dev.letsmoe.drift.era.eraContextLabel

/** Human readable name of the context a queue was started from (`album:<id>`, `radio`, ...). */
fun contextLabel(context: String): String {
    val eraLabel = eraContextLabel(context)
    if (eraLabel != null) {
        return eraLabel
    }
    val kind = context.substringBefore(':')
    return when (kind) {
        "" -> "Your queue"
        "home" -> "Home"
        "recommend" -> "Recommended for you"
        "radio" -> "Radio"
        "liked" -> "Liked songs"
        "album" -> "Album"
        "playlist", "library" -> "Playlist"
        "artist" -> "Artist"
        "podcast" -> "Podcast"
        "search" -> "Search"
        "recap" -> "Your recap"
        "track" -> "Your queue"
        else -> context
    }
}
