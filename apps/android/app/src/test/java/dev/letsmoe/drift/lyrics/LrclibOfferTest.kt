package dev.letsmoe.drift.lyrics

import dev.letsmoe.drift.core.model.LyricLine
import dev.letsmoe.drift.core.model.Lyrics
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LrclibOfferTest {
    private val plain = Lyrics(lines = listOf(LyricLine("hello", 0)), source = "Musixmatch", synced = false)
    private val synced = Lyrics(lines = listOf(LyricLine("hello", 1200)), source = "YouTube", synced = true)

    @Test
    fun plainLyricsWithLrclibOffAreOffered() {
        assertTrue(shouldOfferLrclib(plain, allowLrclib = false))
    }

    @Test
    fun plainLyricsWithLrclibOnAreNotOfferedAgain() {
        assertFalse(shouldOfferLrclib(plain, allowLrclib = true))
    }

    @Test
    fun syncedLyricsNeedNoOffer() {
        assertFalse(shouldOfferLrclib(synced, allowLrclib = false))
        assertFalse(shouldOfferLrclib(synced, allowLrclib = true))
    }

    @Test
    fun noLinesAreNotOffered() {
        assertFalse(shouldOfferLrclib(Lyrics(), allowLrclib = false))
    }
}
