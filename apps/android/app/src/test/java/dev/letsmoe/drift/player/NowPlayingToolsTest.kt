package dev.letsmoe.drift.player

import dev.letsmoe.drift.core.model.Artist
import dev.letsmoe.drift.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NowPlayingToolsTest {
    @Test
    fun rabbitHoleStartsFromTheFirstArtistThatCanBeOpened() {
        val track = Track(videoId = "v", artists = listOf(Artist(name = "Band"), Artist(id = "UC2", name = "Guest")))
        assertEquals("UC2", rabbitHoleArtistId(track))
    }

    @Test
    fun noArtistIdMeansNoRabbitHole() {
        val track = Track(videoId = "v", artists = listOf(Artist(name = "Band")))
        assertNull(rabbitHoleArtistId(track))
        assertNull(rabbitHoleArtistId(Track(videoId = "v")))
    }

    @Test
    fun longPressNamesEachToolAndTheAutoplayState() {
        assertEquals("Sleep timer", NowPlayingTool.Sleep.label)
        assertEquals("Autoplay on", autoplayTooltip(true))
        assertEquals("Autoplay off", autoplayTooltip(false))
    }

    @Test
    fun toolsFollowTheTrack() {
        val withArtist = Track(videoId = "v", artists = listOf(Artist(id = "UC1", name = "Band")))
        assertEquals(
            listOf(NowPlayingTool.Lyrics, NowPlayingTool.Sleep, NowPlayingTool.Equalizer, NowPlayingTool.RabbitHole),
            availableTools(withArtist),
        )
        assertEquals(
            listOf(NowPlayingTool.Lyrics, NowPlayingTool.Sleep, NowPlayingTool.Equalizer),
            availableTools(Track(videoId = "v")),
        )
    }
}
