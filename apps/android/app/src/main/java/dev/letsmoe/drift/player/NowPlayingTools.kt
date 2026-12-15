package dev.letsmoe.drift.player

import dev.letsmoe.drift.core.model.Track

/** The labelled tool buttons of Now Playing, left to right. */
enum class NowPlayingTool(val label: String) {
    Lyrics("Lyrics"),
    Sleep("Sleep"),
    Equalizer("Equaliser"),
    RabbitHole("Rabbit hole"),
}

/** The artist a rabbit hole starts from: the first one that can be opened, null when none can. */
fun rabbitHoleArtistId(track: Track): String? {
    val artist = track.artists.firstOrNull { artist -> artist.id.isNotEmpty() }
    if (artist == null) {
        return null
    }
    return artist.id
}

/** Every tool is always there except the rabbit hole, which needs an artist to start from. */
fun availableTools(track: Track): List<NowPlayingTool> {
    val tools = mutableListOf(NowPlayingTool.Lyrics, NowPlayingTool.Sleep, NowPlayingTool.Equalizer)
    if (rabbitHoleArtistId(track) != null) {
        tools.add(NowPlayingTool.RabbitHole)
    }
    return tools
}
