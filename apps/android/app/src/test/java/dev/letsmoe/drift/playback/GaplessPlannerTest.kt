package dev.letsmoe.drift.playback

import dev.letsmoe.drift.core.model.Album
import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.QueueEntry
import dev.letsmoe.drift.core.model.QueueState
import dev.letsmoe.drift.core.model.RepeatMode
import dev.letsmoe.drift.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GaplessPlannerTest {
    private fun entry(id: Long, albumId: String?, kind: ItemKind = ItemKind.Song): QueueEntry {
        var album: Album? = null
        if (albumId != null) {
            album = Album(id = albumId, name = "Album $albumId")
        }
        return QueueEntry(id = id, track = Track(videoId = "video$id", album = album), kind = kind)
    }

    private fun state(
        entries: List<QueueEntry>,
        index: Int,
        repeat: RepeatMode = RepeatMode.Off,
    ) = QueueState(entries = entries, index = index, repeat = repeat)

    @Test
    fun consecutiveTracksOfOneAlbumAreGapless() {
        val queue = state(listOf(entry(1, "A"), entry(2, "A"), entry(3, "B")), index = 0)
        assertEquals(2L, GaplessPlanner.nextAlbumEntry(queue)?.id)
    }

    @Test
    fun anotherAlbumIsNotGapless() {
        val queue = state(listOf(entry(1, "A"), entry(2, "A"), entry(3, "B")), index = 1)
        assertNull(GaplessPlanner.nextAlbumEntry(queue))
    }

    @Test
    fun tracksWithoutAnAlbumAreNeverGapless() {
        val queue = state(listOf(entry(1, null), entry(2, null), entry(3, ""), entry(4, "")), index = 0)
        assertNull(GaplessPlanner.nextAlbumEntry(queue))
        assertNull(GaplessPlanner.nextAlbumEntry(queue.copy(index = 2)))
    }

    @Test
    fun episodesAreNeverGapless() {
        val queue = state(listOf(entry(1, "A", ItemKind.Episode), entry(2, "A", ItemKind.Episode)), index = 0)
        assertNull(GaplessPlanner.nextAlbumEntry(queue))
    }

    @Test
    fun theEndOfTheQueueHasNoNextEntry() {
        val queue = state(listOf(entry(1, "A"), entry(2, "A")), index = 1)
        assertNull(GaplessPlanner.nextAlbumEntry(queue))
    }

    @Test
    fun repeatAllWrapsToTheFirstEntry() {
        val queue = state(listOf(entry(1, "A"), entry(2, "A")), index = 1, repeat = RepeatMode.All)
        assertEquals(1L, GaplessPlanner.nextAlbumEntry(queue)?.id)
    }

    @Test
    fun aHiddenEntryIsNeverPreparedAsTheNextOne() {
        val queue = state(listOf(entry(1, "A"), entry(2, "A").copy(hidden = true), entry(3, "A")), index = 0)
        assertEquals(3L, GaplessPlanner.nextEntry(queue)?.id)
        assertEquals(3L, GaplessPlanner.nextAlbumEntry(queue)?.id)
    }

    @Test
    fun anUnavailableEntryIsNeverPreparedAsTheNextOne() {
        val queue = state(listOf(entry(1, "A"), entry(2, "A").copy(unavailable = true), entry(3, "A")), index = 0)
        assertEquals(3L, GaplessPlanner.nextEntry(queue)?.id)
        assertEquals(3L, GaplessPlanner.nextAlbumEntry(queue)?.id)
    }

    @Test
    fun nothingIsPreparedWhenEverythingAheadIsUnavailable() {
        val queue = state(listOf(entry(1, "A"), entry(2, "A").copy(unavailable = true)), index = 0)
        assertNull(GaplessPlanner.nextEntry(queue))
        assertNull(GaplessPlanner.entryToPrepare(queue, dataSaver = false))
    }

    @Test
    fun repeatOneNeverAdvances() {
        val queue = state(listOf(entry(1, "A"), entry(2, "A")), index = 0, repeat = RepeatMode.One)
        assertNull(GaplessPlanner.nextAlbumEntry(queue))
    }

    @Test
    fun anEmptyQueueHasNoNextEntry() {
        assertNull(GaplessPlanner.nextAlbumEntry(QueueState.Empty))
    }

    @Test
    fun theNextAlbumSongIsPreparedUnlessDataSaverIsOn() {
        val queue = state(listOf(entry(1, "A"), entry(2, "A")), index = 0)
        assertEquals(2L, GaplessPlanner.entryToPrepare(queue, dataSaver = false)?.id)
        assertNull(GaplessPlanner.entryToPrepare(queue, dataSaver = true))
    }

    @Test
    fun sameAlbumNeedsEqualNonEmptyIds() {
        assertTrue(GaplessPlanner.isSameAlbum(entry(1, "A").track, entry(2, "A").track))
        assertFalse(GaplessPlanner.isSameAlbum(entry(1, "A").track, entry(2, "B").track))
        assertFalse(GaplessPlanner.isSameAlbum(entry(1, "A").track, entry(2, null).track))
    }
}
