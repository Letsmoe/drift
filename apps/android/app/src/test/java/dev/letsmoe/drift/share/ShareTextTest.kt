package dev.letsmoe.drift.share

import dev.letsmoe.drift.core.model.Artist
import dev.letsmoe.drift.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Test

class ShareTextTest {
    private val track = Track(
        videoId = "abc123",
        title = "Midnight City",
        artists = listOf(Artist(id = "1", name = "M83")),
    )

    @Test
    fun linkPointsAtTheSongOnYouTubeMusic() {
        assertEquals("https://music.youtube.com/watch?v=abc123", trackLink("abc123"))
    }

    @Test
    fun creditNamesTitleAndArtist() {
        assertEquals("Midnight City by M83", trackCredit(track))
    }

    @Test
    fun creditJoinsSeveralArtists() {
        val duet = track.copy(artists = listOf(Artist(name = "M83"), Artist(name = "Zola Jesus")))

        assertEquals("Midnight City by M83, Zola Jesus", trackCredit(duet))
    }

    @Test
    fun creditIsJustTheTitleWithoutArtists() {
        assertEquals("Midnight City", trackCredit(track.copy(artists = emptyList())))
    }

    @Test
    fun messageHasTheCreditAndThenTheLink() {
        assertEquals("Midnight City by M83\nhttps://music.youtube.com/watch?v=abc123", shareMessage(track))
    }
}
