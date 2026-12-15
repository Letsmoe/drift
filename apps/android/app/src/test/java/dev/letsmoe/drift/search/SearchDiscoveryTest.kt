package dev.letsmoe.drift.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchDiscoveryTest {
    @Test
    fun moodChipsAreOnlyForPlainSongSearch() {
        assertTrue(offersVibeExamples(podcasts = false, addsToJam = false))
        assertFalse(offersVibeExamples(podcasts = true, addsToJam = false))
        assertFalse(offersVibeExamples(podcasts = false, addsToJam = true))
    }

    @Test
    fun lyricsHintIsNotForPodcasts() {
        assertTrue(offersLyricsHint(podcasts = false))
        assertFalse(offersLyricsHint(podcasts = true))
    }

    @Test
    fun examplesWrapAround() {
        assertEquals(LyricHintExamples[0], lyricHintExampleAt(0))
        assertEquals(LyricHintExamples[0], lyricHintExampleAt(LyricHintExamples.size))
        assertEquals(LyricHintExamples[1], lyricHintExampleAt(LyricHintExamples.size + 1))
        assertEquals(LyricHintExamples.last(), lyricHintExampleAt(-1))
    }
}
