package dev.letsmoe.drift.share

import dev.letsmoe.drift.core.model.Track

/** The page of [videoId] on YouTube Music, which opens in the app or the browser. */
fun trackLink(videoId: String): String = "https://music.youtube.com/watch?v=$videoId"

/** "Title by Artist", or just the title when no artist is known. */
fun trackCredit(track: Track): String {
    if (track.artists.isEmpty()) {
        return track.title
    }
    return "${track.title} by ${track.artistNames}"
}

/** The text that goes along with the card image: the credit and the link on the next line. */
fun shareMessage(track: Track): String = "${trackCredit(track)}\n${trackLink(track.videoId)}"
