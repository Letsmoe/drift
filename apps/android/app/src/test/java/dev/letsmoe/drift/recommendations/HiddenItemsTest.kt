package dev.letsmoe.drift.recommendations

import dev.letsmoe.drift.core.DriftJson
import dev.letsmoe.drift.core.model.Artist
import dev.letsmoe.drift.core.model.HiddenItems
import dev.letsmoe.drift.core.model.QueueState
import dev.letsmoe.drift.core.model.Track
import kotlinx.serialization.decodeFromString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HiddenItemsTest {
    private val fineArtist = Artist(id = "UCfine", name = "Fine")
    private val hiddenArtist = Artist(id = "UChidden", name = "Hidden")

    private fun track(videoId: String, vararg artists: Artist) =
        Track(videoId = videoId, title = videoId, artists = artists.toList())

    @Test
    fun aSongIsHiddenByItsOwnIdOrByAnyOfItsArtists() {
        val items = HiddenItems().withSong(track("a", fineArtist)).withArtist(hiddenArtist.id, hiddenArtist.name)

        assertTrue(items.hides(track("a", fineArtist)))
        assertTrue(items.hides(track("b", fineArtist, hiddenArtist)))
        assertFalse(items.hides(track("c", fineArtist)))
    }

    @Test
    fun anArtistWithoutAnIdIsNeverHidden() {
        val items = HiddenItems().withArtist(hiddenArtist.id, hiddenArtist.name)

        assertFalse(items.hides(track("a", Artist(id = "", name = "Unlinked"))))
        assertFalse(items.hidesArtist(""))
    }

    @Test
    fun hidingTwiceChangesNothingAndTheNewestComesFirst() {
        val once = HiddenItems().withSong(track("a")).withSong(track("b"))

        assertEquals(listOf("b", "a"), once.songs.map { song -> song.track.videoId })
        assertSame(once, once.withSong(track("a")))
    }

    @Test
    fun unhidingTakesTheEntryOutAndLeavesTheRest() {
        val items = HiddenItems()
            .withSong(track("a"))
            .withSong(track("b"))
            .withArtist("UC1", "One")
            .withArtist("UC2", "Two")

        val remaining = items.withoutSong("a").withoutArtist("UC1")

        assertEquals(listOf("b"), remaining.songs.map { song -> song.track.videoId })
        assertEquals(listOf("UC2"), remaining.artists.map { artist -> artist.id })
        assertTrue(remaining.withoutSong("b").withoutArtist("UC2").isEmpty)
    }

    @Test
    fun decodesTheHiddenListOfTheCore() {
        val json = """{"songs":[{"track":{"videoId":"v1","title":"One","artists":[{"id":"UC1","name":"A"}]},"createdAt":"2026-12-01T10:00:00Z"}],"artists":[{"id":"UC2","name":"B","createdAt":"2026-12-02T10:00:00Z"}]}"""

        val items = DriftJson.decodeFromString<HiddenItems>(json)

        assertEquals("One", items.songs.single().track.title)
        assertEquals("B", items.artists.single().name)
        assertTrue(items.hides(track("x", Artist(id = "UC2"))))
    }

    @Test
    fun theQueueStateCarriesTheHiddenFlagOfTheCore() {
        val json = """{"entries":[{"id":1,"track":{"videoId":"a"},"kind":"song"},{"id":2,"track":{"videoId":"b"},"kind":"song","hidden":true}],"index":0}"""

        val state = DriftJson.decodeFromString<QueueState>(json)

        assertFalse(state.entries[0].hidden)
        assertTrue(state.entries[1].hidden)
    }

    @Test
    fun describesWhatIsHidden() {
        val songs = HiddenItems().withSong(track("a")).withSong(track("b"))

        assertEquals("Nothing hidden", describeHidden(HiddenItems()))
        assertEquals("1 song", describeHidden(HiddenItems().withSong(track("a"))))
        assertEquals("2 songs", describeHidden(songs))
        assertEquals("1 artist", describeHidden(HiddenItems().withArtist("UC1", "One")))
        assertEquals("2 songs and 1 artist", describeHidden(songs.withArtist("UC1", "One")))
    }
}
