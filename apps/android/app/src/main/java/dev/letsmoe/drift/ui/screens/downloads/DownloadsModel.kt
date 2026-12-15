package dev.letsmoe.drift.ui.screens.downloads

import dev.letsmoe.drift.core.model.CollectionKind
import dev.letsmoe.drift.core.model.DownloadCollection
import dev.letsmoe.drift.core.model.DownloadItem
import dev.letsmoe.drift.core.model.DownloadState
import dev.letsmoe.drift.core.model.DownloadStatus
import dev.letsmoe.drift.core.model.DownloadSummary
import dev.letsmoe.drift.core.model.SmartDownloadStatus
import dev.letsmoe.drift.core.model.StorageUsage
import dev.letsmoe.drift.ui.formatBytes
import dev.letsmoe.drift.ui.formatSongCount

/** The three kinds of downloaded songs the storage bar tells apart, in the order they are drawn. */
enum class StorageSegmentKind(val label: String) {
    Smart("Smart"),
    Collections("Collections"),
    Songs("Songs"),
}

data class StorageSegment(val kind: StorageSegmentKind, val bytes: Long, val songCount: Int)

/** What the finished downloads take, split by why they are kept. */
data class StorageBreakdown(val totalBytes: Long, val totalSongs: Int, val segments: List<StorageSegment>) {
    /** The segment's share of the total, from 0 to 1; 0 for a kind with no songs. */
    fun fractionOf(kind: StorageSegmentKind): Float {
        if (totalBytes <= 0) {
            return 0f
        }
        val segment = segments.firstOrNull { candidate -> candidate.kind == kind }
        if (segment == null) {
            return 0f
        }
        return segment.bytes.toFloat() / totalBytes.toFloat()
    }
}

/**
 * The core reports the size of every finished file only as one total and the smart set's share of it,
 * so the split between collections and single songs is an estimate: songs are counted per group (a
 * song a collection and a single download both want counts as collection) and the rest of the bytes
 * is shared out by song count.
 */
fun storageBreakdown(
    usage: StorageUsage,
    smartStatus: SmartDownloadStatus,
    smartSongCount: Int,
    collections: List<DownloadCollection>,
): StorageBreakdown {
    val totalSongs = usage.count
    val smartSongs = smartSongCount.coerceIn(0, totalSongs)
    val smartBytes = smartBytesOf(usage, smartStatus, smartSongs)
    val otherSongs = totalSongs - smartSongs
    val collectionSongs = collectionSongCount(collections).coerceAtMost(otherSongs)
    val otherBytes = usage.bytes - smartBytes
    val collectionBytes = shareOf(otherBytes, collectionSongs, otherSongs)
    val segments = listOf(
        StorageSegment(StorageSegmentKind.Smart, smartBytes, smartSongs),
        StorageSegment(StorageSegmentKind.Collections, collectionBytes, collectionSongs),
        StorageSegment(StorageSegmentKind.Songs, otherBytes - collectionBytes, otherSongs - collectionSongs),
    )
    return StorageBreakdown(usage.bytes, totalSongs, segments.filter { segment -> segment.songCount > 0 })
}

private fun smartBytesOf(usage: StorageUsage, smartStatus: SmartDownloadStatus, smartSongs: Int): Long {
    if (smartSongs == 0) {
        return 0
    }
    return smartStatus.usedBytes.coerceIn(0, usage.bytes)
}

private fun collectionSongCount(collections: List<DownloadCollection>): Int =
    collections
        .filter { collection -> collection.kind != CollectionKind.Smart }
        .sumOf { collection -> collection.doneCount }

private fun shareOf(bytes: Long, songs: Int, totalSongs: Int): Long {
    if (totalSongs <= 0) {
        return 0
    }
    return bytes * songs / totalSongs
}

/** A start and a width in pixels for each fraction, laid left to right with [gap] between nonzero ones. */
data class SegmentSpan(val start: Float, val width: Float)

fun segmentSpans(fractions: List<Float>, totalWidth: Float, gap: Float): List<SegmentSpan> {
    val visibleCount = fractions.count { fraction -> fraction > 0f }
    val usableWidth = totalWidth - gap * (visibleCount - 1).coerceAtLeast(0)
    val spans = mutableListOf<SegmentSpan>()
    var start = 0f
    for (fraction in fractions) {
        val width = usableWidth * fraction
        spans.add(SegmentSpan(start, width))
        if (fraction > 0f) {
            start += width + gap
        }
    }
    return spans
}

/** What the status pill in the header says about the queue. */
enum class DownloadsPillKind {
    Paused,
    WaitingForWifi,
    Downloading,
    Failed,
    UpToDate,
}

fun pillKindOf(summary: DownloadSummary): DownloadsPillKind {
    if (summary.paused) {
        return DownloadsPillKind.Paused
    }
    if (summary.blocked) {
        return DownloadsPillKind.WaitingForWifi
    }
    if (summary.queued + summary.downloading > 0) {
        return DownloadsPillKind.Downloading
    }
    if (summary.failed > 0) {
        return DownloadsPillKind.Failed
    }
    return DownloadsPillKind.UpToDate
}

fun pillLabel(kind: DownloadsPillKind, summary: DownloadSummary): String {
    return when (kind) {
        DownloadsPillKind.Paused -> "Paused"
        DownloadsPillKind.WaitingForWifi -> "Waiting for Wi-Fi"
        DownloadsPillKind.Downloading -> "Downloading ${summary.queued + summary.downloading}"
        DownloadsPillKind.Failed -> "${summary.failed} failed"
        DownloadsPillKind.UpToDate -> "Up to date"
    }
}

/** Tapping the pill pauses a running queue and resumes a paused one; the other states have nothing to toggle. */
fun pillTogglesPause(kind: DownloadsPillKind): Boolean =
    kind == DownloadsPillKind.Paused || kind == DownloadsPillKind.Downloading

/** The "N of M songs" line of a collection card. */
fun collectionSubtitle(collection: DownloadCollection): String {
    val progress = "${collection.doneCount} of ${formatSongCount(collection.trackCount)}"
    if (collection.kind == CollectionKind.Smart) {
        return "$progress • automatic"
    }
    if (collection.keep) {
        return "$progress • kept up to date"
    }
    return progress
}

/** The active card's title; with nothing left it reads "All done" while the last rows slide out. */
fun queueHeadline(count: Int): String {
    if (count <= 0) {
        return "All done"
    }
    return "Downloading ${formatSongCount(count)}"
}

fun queueStatusText(status: DownloadStatus): String {
    return when (status.state) {
        DownloadState.Downloading -> downloadingText(status)
        DownloadState.Paused -> "Paused"
        DownloadState.Failed -> status.error
        else -> "Waiting"
    }
}

private fun downloadingText(status: DownloadStatus): String {
    if (status.bytesTotal <= 0) {
        return "Starting"
    }
    return "${formatBytes(status.bytesDone)} of ${formatBytes(status.bytesTotal)}"
}

/** A queue row on screen; a leaving one is already gone from the queue and plays its exit animation. */
data class RetainedQueueItem(val item: DownloadItem, val isLeaving: Boolean)

/**
 * Merges the queue the core reports into the rows on screen: items that are no longer queued stay
 * where they were, marked leaving, until the screen drops them after their exit animation.
 */
fun retainQueue(shown: List<RetainedQueueItem>, incoming: List<DownloadItem>): List<RetainedQueueItem> {
    val incomingIds = incoming.map { item -> item.track.videoId }.toSet()
    val merged = incoming.map { item -> RetainedQueueItem(item, isLeaving = false) }.toMutableList()
    for ((index, retained) in shown.withIndex()) {
        if (retained.item.track.videoId in incomingIds) {
            continue
        }
        merged.add(index.coerceAtMost(merged.size), retained.copy(isLeaving = true))
    }
    return merged
}

fun dropLeaving(shown: List<RetainedQueueItem>): List<RetainedQueueItem> =
    shown.filterNot { retained -> retained.isLeaving }

/** How many rows are listed in full; the rest are summed up as "and N more". */
const val MAX_QUEUE_ROWS = 5

fun hiddenQueueCount(shown: List<RetainedQueueItem>): Int {
    val waitingCount = shown.count { retained -> !retained.isLeaving }
    return (waitingCount - MAX_QUEUE_ROWS).coerceAtLeast(0)
}
