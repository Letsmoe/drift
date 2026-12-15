package dev.letsmoe.drift.discover

import dev.letsmoe.drift.core.model.PreviewSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewWindowTest {
    private fun segment(startSeconds: Double, lengthSeconds: Double = 30.0) =
        PreviewSegment(videoId = "video", startSeconds = startSeconds, lengthSeconds = lengthSeconds)

    @Test
    fun theWindowFollowsTheSegmentWhileTheDurationIsUnknown() {
        val window = previewWindowOf(segment(startSeconds = 60.0), durationMs = null)

        assertEquals(PreviewWindow(startMs = 60_000, endMs = 90_000), window)
    }

    @Test
    fun theWindowFitsInsideAStreamThatIsLongEnough() {
        val window = previewWindowOf(segment(startSeconds = 60.0), durationMs = 200_000)

        assertEquals(PreviewWindow(startMs = 60_000, endMs = 90_000), window)
    }

    @Test
    fun aStreamShorterThanTheCatalogPullsTheStartBack() {
        val window = previewWindowOf(segment(startSeconds = 150.0), durationMs = 170_000)

        assertEquals(PreviewWindow(startMs = 140_000, endMs = 170_000), window)
    }

    @Test
    fun aStreamShorterThanThePreviewPlaysFromTheStart() {
        val window = previewWindowOf(segment(startSeconds = 10.0), durationMs = 20_000)

        assertEquals(PreviewWindow(startMs = 0, endMs = 20_000), window)
    }

    @Test
    fun aNegativeStartIsClampedToZero() {
        val window = previewWindowOf(segment(startSeconds = -5.0), durationMs = null)

        assertEquals(0L, window.startMs)
    }

    @Test
    fun progressRunsFromStartToEndOfTheWindow() {
        val window = PreviewWindow(startMs = 60_000, endMs = 90_000)

        assertEquals(0f, previewProgress(60_000, window), 0.0001f)
        assertEquals(0.5f, previewProgress(75_000, window), 0.0001f)
        assertEquals(1f, previewProgress(90_000, window), 0.0001f)
    }

    @Test
    fun progressStaysInsideZeroAndOne() {
        val window = PreviewWindow(startMs = 60_000, endMs = 90_000)

        assertEquals(0f, previewProgress(10_000, window), 0.0001f)
        assertEquals(1f, previewProgress(200_000, window), 0.0001f)
        assertEquals(0f, previewProgress(5_000, PreviewWindow(0, 0)), 0.0001f)
    }

    @Test
    fun theEndIsReachedAtTheWindowEnd() {
        val window = PreviewWindow(startMs = 60_000, endMs = 90_000)

        assertFalse(hasReachedEnd(89_999, window))
        assertTrue(hasReachedEnd(90_000, window))
    }
}
