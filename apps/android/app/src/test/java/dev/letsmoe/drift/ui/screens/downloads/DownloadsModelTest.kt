package dev.letsmoe.drift.ui.screens.downloads

import dev.letsmoe.drift.core.model.CollectionKind
import dev.letsmoe.drift.core.model.DownloadCollection
import dev.letsmoe.drift.core.model.DownloadItem
import dev.letsmoe.drift.core.model.DownloadState
import dev.letsmoe.drift.core.model.DownloadStatus
import dev.letsmoe.drift.core.model.DownloadSummary
import dev.letsmoe.drift.core.model.SmartDownloadStatus
import dev.letsmoe.drift.core.model.StorageUsage
import dev.letsmoe.drift.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadsModelTest {
    private val megabyte = 1024L * 1024L

    private fun collection(kind: CollectionKind, doneCount: Int, trackCount: Int = doneCount, keep: Boolean = false) =
        DownloadCollection(kind = kind, id = "id", title = "Title", keep = keep, trackCount = trackCount, doneCount = doneCount)

    private fun queued(videoId: String) = DownloadItem(track = Track(videoId = videoId))

    @Test
    fun breakdownSplitsSmartCollectionsAndSingleSongs() {
        val breakdown = storageBreakdown(
            usage = StorageUsage(bytes = 100 * megabyte, count = 20),
            smartStatus = SmartDownloadStatus(enabled = true, usedBytes = 40 * megabyte),
            smartSongCount = 8,
            collections = listOf(collection(CollectionKind.Album, doneCount = 6), collection(CollectionKind.Smart, doneCount = 8)),
        )

        assertEquals(listOf(8, 6, 6), breakdown.segments.map { segment -> segment.songCount })
        assertEquals(40 * megabyte, breakdown.segments[0].bytes)
        assertEquals(30 * megabyte, breakdown.segments[1].bytes)
        assertEquals(30 * megabyte, breakdown.segments[2].bytes)
        assertEquals(0.4f, breakdown.fractionOf(StorageSegmentKind.Smart), 0.001f)
    }

    @Test
    fun breakdownSegmentBytesAddUpToTheTotal() {
        val breakdown = storageBreakdown(
            usage = StorageUsage(bytes = 1_000_003, count = 7),
            smartStatus = SmartDownloadStatus(usedBytes = 123_457),
            smartSongCount = 2,
            collections = listOf(collection(CollectionKind.Playlist, doneCount = 3)),
        )

        assertEquals(1_000_003L, breakdown.segments.sumOf { segment -> segment.bytes })
    }

    @Test
    fun breakdownOfNothingHasNoSegments() {
        val breakdown = storageBreakdown(StorageUsage(), SmartDownloadStatus(), 0, emptyList())

        assertTrue(breakdown.segments.isEmpty())
        assertEquals(0f, breakdown.fractionOf(StorageSegmentKind.Songs), 0f)
    }

    @Test
    fun breakdownNeverCountsMoreCollectionSongsThanAreDownloaded() {
        val breakdown = storageBreakdown(
            usage = StorageUsage(bytes = 10 * megabyte, count = 4),
            smartStatus = SmartDownloadStatus(),
            smartSongCount = 0,
            collections = listOf(collection(CollectionKind.Album, doneCount = 9)),
        )

        assertEquals(1, breakdown.segments.size)
        assertEquals(StorageSegmentKind.Collections, breakdown.segments[0].kind)
        assertEquals(4, breakdown.segments[0].songCount)
    }

    @Test
    fun breakdownIgnoresSmartBytesWithoutSmartSongs() {
        val breakdown = storageBreakdown(
            usage = StorageUsage(bytes = 10 * megabyte, count = 2),
            smartStatus = SmartDownloadStatus(usedBytes = 5 * megabyte),
            smartSongCount = 0,
            collections = emptyList(),
        )

        assertEquals(listOf(StorageSegmentKind.Songs), breakdown.segments.map { segment -> segment.kind })
    }

    @Test
    fun spansLeaveAGapBetweenVisibleSegmentsOnly() {
        val spans = segmentSpans(listOf(0.5f, 0f, 0.5f), totalWidth = 104f, gap = 4f)

        assertEquals(0f, spans[0].start, 0.001f)
        assertEquals(50f, spans[0].width, 0.001f)
        assertEquals(0f, spans[1].width, 0.001f)
        assertEquals(54f, spans[2].start, 0.001f)
        assertEquals(50f, spans[2].width, 0.001f)
    }

    @Test
    fun spansOfASingleSegmentFillTheBar() {
        val spans = segmentSpans(listOf(1f, 0f, 0f), totalWidth = 200f, gap = 4f)

        assertEquals(200f, spans[0].width, 0.001f)
    }

    @Test
    fun pillPrefersPausedOverBlockedOverRunning() {
        assertEquals(DownloadsPillKind.Paused, pillKindOf(DownloadSummary(paused = true, blocked = true, queued = 2)))
        assertEquals(DownloadsPillKind.WaitingForWifi, pillKindOf(DownloadSummary(blocked = true, queued = 2)))
        assertEquals(DownloadsPillKind.Downloading, pillKindOf(DownloadSummary(downloading = 1, failed = 1)))
        assertEquals(DownloadsPillKind.Failed, pillKindOf(DownloadSummary(failed = 2)))
        assertEquals(DownloadsPillKind.UpToDate, pillKindOf(DownloadSummary(done = 10)))
    }

    @Test
    fun pillLabelsCountTheQueue() {
        val summary = DownloadSummary(queued = 2, downloading = 1, failed = 3)

        assertEquals("Downloading 3", pillLabel(DownloadsPillKind.Downloading, summary))
        assertEquals("3 failed", pillLabel(DownloadsPillKind.Failed, summary))
        assertEquals("Paused", pillLabel(DownloadsPillKind.Paused, summary))
    }

    @Test
    fun onlyPausedAndRunningPillsTogglePause() {
        assertTrue(pillTogglesPause(DownloadsPillKind.Paused))
        assertTrue(pillTogglesPause(DownloadsPillKind.Downloading))
        assertFalse(pillTogglesPause(DownloadsPillKind.UpToDate))
        assertFalse(pillTogglesPause(DownloadsPillKind.WaitingForWifi))
    }

    @Test
    fun collectionSubtitlesTellKeptAndAutomaticCollections() {
        assertEquals("3 of 10 songs", collectionSubtitle(collection(CollectionKind.Album, 3, 10)))
        assertEquals("3 of 10 songs • kept up to date", collectionSubtitle(collection(CollectionKind.Playlist, 3, 10, keep = true)))
        assertEquals("1 of 1 song • automatic", collectionSubtitle(collection(CollectionKind.Smart, 1, 1, keep = true)))
    }

    @Test
    fun queueStatusTextFollowsTheState() {
        assertEquals("Waiting", queueStatusText(DownloadStatus(state = DownloadState.Queued)))
        assertEquals("Paused", queueStatusText(DownloadStatus(state = DownloadState.Paused)))
        assertEquals("Starting", queueStatusText(DownloadStatus(state = DownloadState.Downloading)))
        assertEquals("boom", queueStatusText(DownloadStatus(state = DownloadState.Failed, error = "boom")))
        assertEquals(
            "1.0 MB of 4.0 MB",
            queueStatusText(
                DownloadStatus(state = DownloadState.Downloading, bytesDone = megabyte, bytesTotal = 4 * megabyte),
            ),
        )
    }

    @Test
    fun queueHeadlineCountsSongsAndSaysDoneWhenEmpty() {
        assertEquals("Downloading 1 song", queueHeadline(1))
        assertEquals("Downloading 12 songs", queueHeadline(12))
        assertEquals("All done", queueHeadline(0))
    }

    @Test
    fun retainedQueueKeepsFinishedItemsInPlaceAsLeaving() {
        val shown = retainQueue(emptyList(), listOf(queued("a"), queued("b"), queued("c")))

        val merged = retainQueue(shown, listOf(queued("a"), queued("c")))

        assertEquals(listOf("a", "b", "c"), merged.map { retained -> retained.item.track.videoId })
        assertEquals(listOf(false, true, false), merged.map { retained -> retained.isLeaving })
    }

    @Test
    fun droppingLeavingItemsKeepsTheWaitingOnes() {
        val shown = retainQueue(retainQueue(emptyList(), listOf(queued("a"), queued("b"))), listOf(queued("b")))

        val remaining = dropLeaving(shown)

        assertEquals(listOf("b"), remaining.map { retained -> retained.item.track.videoId })
    }

    @Test
    fun anItemThatComesBackStopsLeaving() {
        val shown = retainQueue(retainQueue(emptyList(), listOf(queued("a"))), emptyList())

        val merged = retainQueue(shown, listOf(queued("a")))

        assertFalse(merged.single().isLeaving)
    }

    @Test
    fun hiddenQueueCountIgnoresLeavingItems() {
        val items = (1..8).map { number -> queued("v$number") }
        val shown = retainQueue(retainQueue(emptyList(), items), items.drop(1))

        assertEquals(2, hiddenQueueCount(shown))
    }
}
