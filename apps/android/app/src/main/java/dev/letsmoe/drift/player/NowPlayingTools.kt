package dev.letsmoe.drift.player

import dev.letsmoe.drift.core.model.Track

/** The tool buttons of Now Playing between autoplay and the queue, left to right; [label] is what a long press shows. */
enum class NowPlayingTool(val label: String) {
    Lyrics("Lyrics"),
    Sleep("Sleep timer"),
    Equalizer("Equaliser"),
    RabbitHole("Rabbit hole"),
}

/** What a long press on the autoplay button says, including its current state. */
fun autoplayTooltip(isOn: Boolean): String {
    if (isOn) {
        return "Autoplay on"
    }
    return "Autoplay off"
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
