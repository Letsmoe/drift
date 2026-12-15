package dev.letsmoe.drift.lyrics

import dev.letsmoe.drift.core.model.Lyrics

/** What the core sends to lrclib.net, shown wherever the opt-in is offered. */
const val LRCLIB_PRIVACY_NOTE =
    "When YouTube has no timed lyrics, the song's title, artist, album and length are sent to lrclib.net."

/**
 * Whether the lyrics view offers the LRCLIB opt-in below lyrics it found. Plain lyrics are what
 * LRCLIB could improve on, and only while it is off: with it on, plain lyrics are all there is.
 */
fun shouldOfferLrclib(lyrics: Lyrics, allowLrclib: Boolean): Boolean {
    if (allowLrclib) {
        return false
    }
    if (lyrics.synced) {
        return false
    }
    return lyrics.lines.isNotEmpty()
}
