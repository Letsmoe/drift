package dev.letsmoe.drift.lyrics

import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.Lyrics
import dev.letsmoe.drift.core.model.QueueEntry
import dev.letsmoe.drift.core.model.QueueState
import dev.letsmoe.drift.core.model.Track
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsPrefetcherTest {
    private fun entry(videoId: String, kind: ItemKind = ItemKind.Song, hidden: Boolean = false) =
        QueueEntry(id = videoId.hashCode().toLong(), track = Track(videoId = videoId), kind = kind, hidden = hidden)

    private fun state(index: Int, vararg entries: QueueEntry) = QueueState(entries = entries.toList(), index = index)

    private fun videoIds(state: QueueState): List<String> = tracksToPrefetch(state).map { track -> track.videoId }

    @Test
    fun theCurrentAndTheNextSongAreWorthPrefetching() {
        val queue = state(1, entry("old"), entry("now"), entry("next"), entry("later"))
        assertEquals(listOf("now", "next"), videoIds(queue))
    }

    @Test
    fun aHiddenNextSongIsSteppedOver() {
        val queue = state(0, entry("now"), entry("hidden", hidden = true), entry("next"))
        assertEquals(listOf("now", "next"), videoIds(queue))
    }

    @Test
    fun anUnavailableNextSongIsSteppedOver() {
        val queue = state(0, entry("now"), entry("locked").copy(unavailable = true), entry("next"))
        assertEquals(listOf("now", "next"), videoIds(queue))
    }

    @Test
    fun episodesHaveNoLyrics() {
        val queue = state(0, entry("now"), entry("talk", kind = ItemKind.Episode))
        assertEquals(listOf("now"), videoIds(queue))
    }

    @Test
    fun anEmptyQueueHasNothingToPrefetch() {
        assertEquals(emptyList<String>(), videoIds(QueueState.Empty))
    }

    @Test
    fun theLastSongHasNoNext() {
        val queue = state(1, entry("old"), entry("now"))
        assertEquals(listOf("now"), videoIds(queue))
    }

    @Test
    fun dataSaverPrefetchesOnlyThePlayingSong() {
        val queue = state(0, entry("now"), entry("next"))
        assertEquals(listOf("now"), tracksToPrefetch(queue, dataSaver = true).map { track -> track.videoId })
    }

    @Test
    fun turningDataSaverOnStopsAskingForTheNextSong() = runBlocking {
        val asked = CopyOnWriteArrayList<String>()
        val repository = LyricsRepository { track, _ ->
            asked.add(track.videoId)
            Lyrics()
        }
        val queue = MutableStateFlow(state(0, entry("a"), entry("b")))
        val dataSaver = MutableStateFlow(true)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        LyricsPrefetcher(queue, MutableStateFlow(false), dataSaver, repository, scope).start()

        waitUntil { asked.size == 1 }
        delay(100)
        assertEquals(listOf("a"), asked.toList())

        dataSaver.value = false
        waitUntil { asked.contains("b") }
        assertEquals(true, asked.contains("b"))
        scope.cancel()
    }

    @Test
    fun lookupsFollowTheQueueAndRestartOnlyWhenTheSongsChange() = runBlocking {
        val asked = CopyOnWriteArrayList<String>()
        val repository = LyricsRepository { track, _ ->
            asked.add(track.videoId)
            Lyrics()
        }
        val queue = MutableStateFlow(state(0, entry("a"), entry("b"), entry("c")))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        LyricsPrefetcher(queue, MutableStateFlow(false), MutableStateFlow(false), repository, scope).start()

        waitUntil { asked.size == 2 }
        assertEquals(listOf("a", "b"), asked.toList())

        // Same two songs with another queue behind them: nothing is asked twice.
        queue.value = state(0, entry("a"), entry("b"), entry("d"))
        delay(100)
        assertEquals(2, asked.size)

        queue.value = state(1, entry("a"), entry("b"), entry("d"))
        waitUntil { asked.size == 3 }
        assertEquals(listOf("a", "b", "d"), asked.toList())
        scope.cancel()
    }

    private suspend fun waitUntil(condition: () -> Boolean) {
        repeat(100) {
            if (condition()) {
                return
            }
            delay(20)
        }
    }
}
