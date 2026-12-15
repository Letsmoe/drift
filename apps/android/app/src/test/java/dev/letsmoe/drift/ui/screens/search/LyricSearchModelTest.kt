package dev.letsmoe.drift.ui.screens.search

import dev.letsmoe.drift.core.model.LyricMatch
import dev.letsmoe.drift.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricSearchModelTest {
    @Test
    fun fiveWordsLookLikeALyricLine() {
        assertTrue(looksLikeLyricLine("is this the real life"))
        assertTrue(looksLikeLyricLine("  Never gonna give you up, never gonna let you down  "))
    }

    @Test
    fun shortQueriesAreTitlesAndNames() {
        assertFalse(looksLikeLyricLine("bohemian rhapsody"))
        assertFalse(looksLikeLyricLine("daft punk one more"))
        assertFalse(looksLikeLyricLine(""))
    }

    @Test
    fun punctuationAndSpacingDoNotCountAsWords() {
        assertFalse(looksLikeLyricLine("is this - the ... real"))
    }

    @Test
    fun anArtistNameInTheQueryMakesItANormalSearch() {
        val artists = listOf("Daft Punk")
        assertFalse(looksLikeLyricLine("daft punk around the world live", artists))
        assertTrue(looksLikeLyricLine("around the world around the world", artists))
    }

    @Test
    fun anArtistNameMustMatchWholeWords() {
        assertTrue(looksLikeLyricLine("the queens of the stone age", listOf("Queen")))
        assertFalse(looksLikeLyricLine("queen we will rock you now", listOf("Queen")))
    }

    @Test
    fun matchedWordsOfTheSnippetAreHighlightedAsOnePhrase() {
        val snippet = "Is this the real life? Is this just fantasy?"
        val ranges = highlightRanges(snippet, "is this the real life is this just fantasy")
        assertEquals(
            listOf("Is this the real life", "Is this just fantasy"),
            ranges.map { range -> snippet.substring(range.start, range.end) },
        )
    }

    @Test
    fun wordsOutsideTheQueryStayPlain() {
        val snippet = "Caught in a landslide, no escape"
        val ranges = highlightRanges(snippet, "caught in a landslide")
        assertEquals(listOf("Caught in a landslide"), ranges.map { range -> snippet.substring(range.start, range.end) })
    }

    @Test
    fun aQuoteInsideAWordDoesNotSplitIt() {
        val snippet = "We're no strangers to love"
        val ranges = highlightRanges(snippet, "were no strangers")
        assertEquals(listOf("We're no strangers"), ranges.map { range -> snippet.substring(range.start, range.end) })
    }

    @Test
    fun aTrailingQuoteIsLeftOutOfTheHighlight() {
        val snippet = "Lovin' you is easy"
        val ranges = highlightRanges(snippet, "lovin you")
        assertEquals(listOf("Lovin' you"), ranges.map { range -> snippet.substring(range.start, range.end) })
        assertEquals(HighlightRange(0, 10), ranges.single())
    }

    @Test
    fun nothingIsHighlightedWithoutSharedWords() {
        assertEquals(emptyList<HighlightRange>(), highlightRanges("completely different", "never gonna give"))
        assertEquals(emptyList<HighlightRange>(), highlightRanges("anything", ""))
    }

    @Test
    fun matchesSplitIntoThoseWithAndWithoutASnippet() {
        val matches = listOf(
            LyricMatch(Track(videoId = "a"), snippet = "line"),
            LyricMatch(Track(videoId = "b")),
        )
        assertEquals(listOf("a"), matches.withSnippets().map { match -> match.track.videoId })
        assertEquals(listOf("b"), matches.withoutSnippets().map { match -> match.track.videoId })
    }
}
