package dev.letsmoe.drift.discover

import dev.letsmoe.drift.core.model.PreviewSegment

/** The stretch of the stream a preview plays, in milliseconds from the start of the track. */
data class PreviewWindow(val startMs: Long, val endMs: Long) {
    val lengthMs: Long
        get() = endMs - startMs
}

private const val MILLIS_PER_SECOND = 1000.0

/**
 * Where the preview of [segment] starts and ends in a stream that is [durationMs] long (null while
 * unknown). The core chose the segment from the catalog's duration, so a stream that turns out
 * shorter pulls the window back to fit instead of seeking past the end.
 */
fun previewWindowOf(segment: PreviewSegment, durationMs: Long?): PreviewWindow {
    val lengthMs = (segment.lengthSeconds * MILLIS_PER_SECOND).toLong().coerceAtLeast(0)
    val wantedStartMs = (segment.startSeconds * MILLIS_PER_SECOND).toLong().coerceAtLeast(0)
    if (durationMs == null || durationMs <= 0) {
        return PreviewWindow(wantedStartMs, wantedStartMs + lengthMs)
    }
    val latestStartMs = (durationMs - lengthMs).coerceAtLeast(0)
    val startMs = wantedStartMs.coerceAtMost(latestStartMs)
    return PreviewWindow(startMs, (startMs + lengthMs).coerceAtMost(durationMs))
}

/** How far through the preview [positionMs] is, from 0 to 1. */
fun previewProgress(positionMs: Long, window: PreviewWindow): Float {
    if (window.lengthMs <= 0) {
        return 0f
    }
    return ((positionMs - window.startMs).toFloat() / window.lengthMs).coerceIn(0f, 1f)
}

/** True once playback has reached the end of the preview, which then loops back to its start. */
fun hasReachedEnd(positionMs: Long, window: PreviewWindow): Boolean = positionMs >= window.endMs
