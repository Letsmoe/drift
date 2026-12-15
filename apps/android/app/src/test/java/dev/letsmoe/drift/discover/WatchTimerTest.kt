package dev.letsmoe.drift.discover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchTimerTest {
    @Test
    fun countsTheTimeSpentPlaying() {
        val timer = WatchTimer()

        timer.start(nowMs = 1_000)

        assertEquals(3_000L, timer.watchedMs(nowMs = 4_000))
        assertTrue(timer.isPlaying)
    }

    @Test
    fun pausedTimeDoesNotCount() {
        val timer = WatchTimer()
        timer.start(nowMs = 0)
        timer.pause(nowMs = 2_000)

        timer.start(nowMs = 10_000)
        timer.pause(nowMs = 11_000)

        assertEquals(3_000L, timer.watchedMs(nowMs = 60_000))
        assertFalse(timer.isPlaying)
    }

    @Test
    fun startingTwiceKeepsTheFirstStart() {
        val timer = WatchTimer()
        timer.start(nowMs = 0)
        timer.start(nowMs = 5_000)

        assertEquals(8_000L, timer.watchedMs(nowMs = 8_000))
    }

    @Test
    fun pausingWithoutStartingChangesNothing() {
        val timer = WatchTimer()

        timer.pause(nowMs = 5_000)

        assertEquals(0L, timer.watchedMs(nowMs = 9_000))
    }

    @Test
    fun reportsSeconds() {
        val timer = WatchTimer()
        timer.start(nowMs = 0)

        assertEquals(2.5, timer.watchedSeconds(nowMs = 2_500), 0.0001)
    }
}
