package dev.letsmoe.drift.lyrics

import dev.letsmoe.drift.core.model.LyricLine
import dev.letsmoe.drift.core.model.Lyrics
import dev.letsmoe.drift.core.model.Track
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsRepositoryTest {
    private val lyrics = Lyrics(lines = listOf(LyricLine("hello", 0)), source = "Test", synced = false)
    private val firstTrack = Track(videoId = "first")
    private val secondTrack = Track(videoId = "second")

    @Test
    fun remembersTheAnswerForTheCurrentTrack() = runBlocking {
        var fetches = 0
        val repository = LyricsRepository { _, _ ->
            fetches += 1
            lyrics
        }
        assertEquals(LyricsState.Found(lyrics), repository.load(firstTrack, false))
        assertEquals(LyricsState.Found(lyrics), repository.load(firstTrack, false))
        assertEquals(1, fetches)
    }

    @Test
    fun remembersSeveralTracksAtOnce() = runBlocking {
        val repository = LyricsRepository { _, _ -> lyrics }
        repository.load(firstTrack, false)
        repository.load(secondTrack, false)
        assertEquals(LyricsState.Found(lyrics), repository.cached(firstTrack, false))
        assertEquals(LyricsState.Found(lyrics), repository.cached(secondTrack, false))
    }

    @Test
    fun forgetsTheLeastRecentlyUsedTrackWhenFull() = runBlocking {
        val repository = LyricsRepository(capacity = 2) { _, _ -> lyrics }
        val thirdTrack = Track(videoId = "third")
        repository.load(firstTrack, false)
        repository.load(secondTrack, false)
        repository.cached(firstTrack, false)
        repository.load(thirdTrack, false)
        assertNull(repository.cached(secondTrack, false))
        assertEquals(LyricsState.Found(lyrics), repository.cached(firstTrack, false))
        assertEquals(LyricsState.Found(lyrics), repository.cached(thirdTrack, false))
    }

    @Test
    fun aPrefetchedTrackOpensWithoutFetching() = runBlocking {
        var fetches = 0
        val repository = LyricsRepository { _, _ ->
            fetches += 1
            lyrics
        }
        repository.prefetch(secondTrack, false)
        assertEquals(LyricsState.Found(lyrics), repository.cached(secondTrack, false))
        assertEquals(LyricsState.Found(lyrics), repository.load(secondTrack, false))
        assertEquals(1, fetches)
    }

    @Test
    fun changingTheLrclibSettingFetchesAgain() = runBlocking {
        var fetches = 0
        val repository = LyricsRepository { _, _ ->
            fetches += 1
            null
        }
        repository.load(firstTrack, false)
        repository.load(firstTrack, true)
        assertEquals(2, fetches)
    }

    @Test
    fun noLyricsAreRememberedAsMissing() = runBlocking {
        val repository = LyricsRepository { _, _ -> null }
        assertEquals(LyricsState.Missing, repository.load(firstTrack, false))
        assertEquals(LyricsState.Missing, repository.cached(firstTrack, false))
    }

    @Test
    fun failuresAreReportedAndRetried() = runBlocking {
        var shouldFail = true
        val repository = LyricsRepository { _, _ ->
            if (shouldFail) {
                throw IOException("offline")
            }
            lyrics
        }
        assertEquals(LyricsState.Failed, repository.load(firstTrack, false))
        assertNull(repository.cached(firstTrack, false))

        shouldFail = false
        assertEquals(LyricsState.Found(lyrics), repository.load(firstTrack, false))
    }
}
