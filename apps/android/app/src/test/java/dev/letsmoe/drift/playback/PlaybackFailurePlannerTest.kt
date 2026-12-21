package dev.letsmoe.drift.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackFailurePlannerTest {
    @Test
    fun anErrorOnASongThatCanPlayIsReportedAsBefore() {
        assertEquals(FailureResponse.Report, PlaybackFailurePlanner.respond(isUnavailable = false, skippedInARow = 0))
        assertEquals(FailureResponse.Report, PlaybackFailurePlanner.respond(isUnavailable = false, skippedInARow = 9))
    }

    @Test
    fun aRegionLockedSongIsSkippedAtOnceWithoutARetry() {
        assertEquals(FailureResponse.SkipUnavailable, PlaybackFailurePlanner.respond(isUnavailable = true, skippedInARow = 0))
    }

    @Test
    fun skippingStopsAfterAFewLockedSongsInARow() {
        val last = PlaybackFailurePlanner.MAXIMUM_SKIPS_IN_A_ROW - 1
        assertEquals(FailureResponse.SkipUnavailable, PlaybackFailurePlanner.respond(isUnavailable = true, skippedInARow = last))
        assertEquals(
            FailureResponse.StopUnavailable,
            PlaybackFailurePlanner.respond(isUnavailable = true, skippedInARow = PlaybackFailurePlanner.MAXIMUM_SKIPS_IN_A_ROW),
        )
    }

    @Test
    fun theNoticeNamesTheSkippedSong() {
        assertEquals("Hello is not available in your country.", PlaybackFailurePlanner.skippedNotice("Hello"))
        assertEquals("This song is not available in your country.", PlaybackFailurePlanner.skippedNotice(""))
    }
}
