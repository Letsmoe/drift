package dev.letsmoe.drift.discover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewSignalsTest {
    @Test
    fun aQuickSwipeIsASkip() {
        assertEquals(PreviewOutcome.Skipped, previewOutcomeOf(0.0))
        assertEquals(PreviewOutcome.Skipped, previewOutcomeOf(4.9))
    }

    @Test
    fun aMiddlingViewIsOnlySeen() {
        assertEquals(PreviewOutcome.Seen, previewOutcomeOf(5.0))
        assertEquals(PreviewOutcome.Seen, previewOutcomeOf(14.9))
    }

    @Test
    fun aLongListenIsInterest() {
        assertEquals(PreviewOutcome.Listened, previewOutcomeOf(15.0))
        assertEquals(PreviewOutcome.Listened, previewOutcomeOf(90.0))
    }

    @Test
    fun aFirstViewIsAlwaysReported() {
        assertTrue(shouldReportView(reported = null, outcome = PreviewOutcome.Skipped))
        assertTrue(shouldReportView(reported = null, outcome = PreviewOutcome.Listened))
    }

    @Test
    fun comingBackAndListeningMoreRaisesTheVerdict() {
        assertTrue(shouldReportView(reported = PreviewOutcome.Skipped, outcome = PreviewOutcome.Seen))
        assertTrue(shouldReportView(reported = PreviewOutcome.Seen, outcome = PreviewOutcome.Listened))
    }

    @Test
    fun theSameOrALowerVerdictIsNeverReportedTwice() {
        assertFalse(shouldReportView(reported = PreviewOutcome.Skipped, outcome = PreviewOutcome.Skipped))
        assertFalse(shouldReportView(reported = PreviewOutcome.Listened, outcome = PreviewOutcome.Seen))
    }
}
