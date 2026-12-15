package dev.letsmoe.drift.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerPlannerTest {
    private val minuteMs = 60_000L

    private fun situation(nowMs: Long, isPlaying: Boolean = true, currentEntryId: Long? = 1L) =
        SleepTimerSituation(nowMs, isPlaying, currentEntryId)

    @Test
    fun countdownEndsTheGivenDurationFromNow() {
        val state = SleepTimerPlanner.startCountdown(nowMs = 1_000, durationMs = 5 * minuteMs)
        assertEquals(SleepTimerState.Countdown(1_000 + 5 * minuteMs), state)
    }

    @Test
    fun remainingTimeCountsDownAndNeverGoesNegative() {
        val state = SleepTimerState.Countdown(endsAtMs = 10_000)
        assertEquals(4_000L, SleepTimerPlanner.remainingMs(state, nowMs = 6_000))
        assertEquals(0L, SleepTimerPlanner.remainingMs(state, nowMs = 20_000))
    }

    @Test
    fun noRemainingTimeToShowForOffAndEndOfSong() {
        assertNull(SleepTimerPlanner.remainingMs(SleepTimerState.Off, nowMs = 0))
        assertNull(SleepTimerPlanner.remainingMs(SleepTimerState.EndOfSong(1), nowMs = 0))
    }

    @Test
    fun countdownKeepsRunningBeforeItsEnd() {
        val state = SleepTimerState.Countdown(endsAtMs = 10_000)
        val tick = SleepTimerPlanner.tick(state, situation(nowMs = 9_999))
        assertEquals(state, tick.state)
        assertEquals(SleepTimerAction.None, tick.action)
    }

    @Test
    fun countdownStartsFadingWhenItRunsOut() {
        val state = SleepTimerState.Countdown(endsAtMs = 10_000)
        val tick = SleepTimerPlanner.tick(state, situation(nowMs = 10_200))
        assertEquals(SleepTimerState.Fading(startedAtMs = 10_200), tick.state)
        assertEquals(SleepTimerAction.None, tick.action)
    }

    @Test
    fun countdownRunningOutWhilePausedJustEnds() {
        val state = SleepTimerState.Countdown(endsAtMs = 10_000)
        val tick = SleepTimerPlanner.tick(state, situation(nowMs = 11_000, isPlaying = false))
        assertEquals(SleepTimerState.Off, tick.state)
        assertEquals(SleepTimerAction.None, tick.action)
    }

    @Test
    fun fadeKeepsGoingThenPausesAfterTheFadeLength() {
        val state = SleepTimerState.Fading(startedAtMs = 0)
        val midway = SleepTimerPlanner.tick(state, situation(nowMs = SLEEP_FADE_MS - 1))
        assertEquals(state, midway.state)
        assertEquals(SleepTimerAction.None, midway.action)

        val done = SleepTimerPlanner.tick(state, situation(nowMs = SLEEP_FADE_MS))
        assertEquals(SleepTimerState.Off, done.state)
        assertEquals(SleepTimerAction.Pause, done.action)
    }

    @Test
    fun fadeEndsWithoutPausingWhenTheUserPausedFirst() {
        val tick = SleepTimerPlanner.tick(SleepTimerState.Fading(0), situation(nowMs = 3_000, isPlaying = false))
        assertEquals(SleepTimerState.Off, tick.state)
        assertEquals(SleepTimerAction.None, tick.action)
    }

    @Test
    fun volumeFadesFromFullToSilenceAndStaysFullOtherwise() {
        val state = SleepTimerState.Fading(startedAtMs = 1_000)
        assertEquals(1f, SleepTimerPlanner.volumeFactor(state, nowMs = 1_000), 0.001f)
        assertEquals(0.5f, SleepTimerPlanner.volumeFactor(state, nowMs = 1_000 + SLEEP_FADE_MS / 2), 0.001f)
        assertEquals(0f, SleepTimerPlanner.volumeFactor(state, nowMs = 1_000 + SLEEP_FADE_MS), 0.001f)
        assertEquals(0f, SleepTimerPlanner.volumeFactor(state, nowMs = 1_000 + 2 * SLEEP_FADE_MS), 0.001f)
        assertEquals(1f, SleepTimerPlanner.volumeFactor(SleepTimerState.Countdown(5_000), nowMs = 9_000), 0.001f)
        assertEquals(1f, SleepTimerPlanner.volumeFactor(SleepTimerState.Off, nowMs = 0), 0.001f)
    }

    @Test
    fun volumeNeverRisesWhileFading() {
        val state = SleepTimerState.Fading(startedAtMs = 0)
        var previous = 1f
        for (nowMs in 0..SLEEP_FADE_MS step 250) {
            val factor = SleepTimerPlanner.volumeFactor(state, nowMs)
            assertTrue(factor <= previous)
            previous = factor
        }
    }

    @Test
    fun extendingACountdownAddsToItsEnd() {
        val state = SleepTimerState.Countdown(endsAtMs = 100_000)
        val extended = SleepTimerPlanner.extend(state, nowMs = 50_000, extraMs = SLEEP_EXTEND_MS)
        assertEquals(SleepTimerState.Countdown(100_000 + SLEEP_EXTEND_MS), extended)
    }

    @Test
    fun extendingAFadeStartsAFreshCountdownFromNow() {
        val extended = SleepTimerPlanner.extend(SleepTimerState.Fading(0), nowMs = 8_000, extraMs = SLEEP_EXTEND_MS)
        assertEquals(SleepTimerState.Countdown(8_000 + SLEEP_EXTEND_MS), extended)
        assertEquals(1f, SleepTimerPlanner.volumeFactor(extended, nowMs = 8_000), 0.001f)
    }

    @Test
    fun extendingLeavesEndOfSongAndOffAlone() {
        assertEquals(SleepTimerState.Off, SleepTimerPlanner.extend(SleepTimerState.Off, 0, SLEEP_EXTEND_MS))
        val endOfSong = SleepTimerState.EndOfSong(3)
        assertEquals(endOfSong, SleepTimerPlanner.extend(endOfSong, 0, SLEEP_EXTEND_MS))
    }

    @Test
    fun endOfSongNeedsACurrentSong() {
        assertEquals(SleepTimerState.EndOfSong(7), SleepTimerPlanner.startEndOfSong(7))
        assertEquals(SleepTimerState.Off, SleepTimerPlanner.startEndOfSong(null))
    }

    @Test
    fun endOfSongStopsPlaybackAfterTheSongOnly() {
        assertTrue(SleepTimerPlanner.stopsAfterSong(SleepTimerState.EndOfSong(1)))
        assertFalse(SleepTimerPlanner.stopsAfterSong(SleepTimerState.Countdown(10)))
        assertFalse(SleepTimerPlanner.stopsAfterSong(SleepTimerState.Fading(0)))
        assertFalse(SleepTimerPlanner.stopsAfterSong(SleepTimerState.Off))
    }

    @Test
    fun endOfSongFollowsASkipToAnotherSong() {
        val tick = SleepTimerPlanner.tick(SleepTimerState.EndOfSong(1), situation(nowMs = 0, currentEntryId = 2))
        assertEquals(SleepTimerState.EndOfSong(2), tick.state)
        assertEquals(SleepTimerAction.None, tick.action)
    }

    @Test
    fun endOfSongEndsWhenTheQueueIsEmptied() {
        val tick = SleepTimerPlanner.tick(SleepTimerState.EndOfSong(1), situation(nowMs = 0, currentEntryId = null))
        assertEquals(SleepTimerState.Off, tick.state)
    }

    @Test
    fun endOfSongRestsOnTheNextEntryWhenTheQueueMoved() {
        assertTrue(SleepTimerPlanner.restsOnNextEntry(endedEntryId = 1, queueMoved = true, newEntryId = 2))
    }

    @Test
    fun endOfSongStaysOnTheEndedSongAtTheEndOfTheQueue() {
        assertFalse(SleepTimerPlanner.restsOnNextEntry(endedEntryId = 1, queueMoved = false, newEntryId = 1))
        assertFalse(SleepTimerPlanner.restsOnNextEntry(endedEntryId = 1, queueMoved = false, newEntryId = null))
    }

    @Test
    fun endOfSongStaysOnTheEndedSongWithRepeatOne() {
        assertFalse(SleepTimerPlanner.restsOnNextEntry(endedEntryId = 1, queueMoved = true, newEntryId = 1))
    }

    @Test
    fun offStaysOff() {
        val tick = SleepTimerPlanner.tick(SleepTimerState.Off, situation(nowMs = 0))
        assertEquals(SleepTimerState.Off, tick.state)
        assertEquals(SleepTimerAction.None, tick.action)
    }
}
