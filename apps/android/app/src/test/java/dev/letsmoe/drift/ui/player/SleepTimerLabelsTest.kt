package dev.letsmoe.drift.ui.player

import dev.letsmoe.drift.playback.SleepTimerState
import org.junit.Assert.assertEquals
import org.junit.Test

class SleepTimerLabelsTest {
    @Test
    fun showsMinutesAndSecondsUnderAnHour() {
        assertEquals("0:00", formatSleepRemaining(0))
        assertEquals("4:07", formatSleepRemaining(247))
        assertEquals("59:59", formatSleepRemaining(3599))
    }

    @Test
    fun showsHoursFromAnHourUp() {
        assertEquals("1:00:00", formatSleepRemaining(3600))
        assertEquals("1:02:03", formatSleepRemaining(3723))
    }

    @Test
    fun roundsPartialSecondsUp() {
        assertEquals(0L, wholeSecondsLeft(0))
        assertEquals(1L, wholeSecondsLeft(1))
        assertEquals(1L, wholeSecondsLeft(1000))
        assertEquals(2L, wholeSecondsLeft(1001))
    }

    @Test
    fun describesEachTimerKind() {
        assertEquals("5:00", sleepTimerText(SleepTimerState.Countdown(0), 300))
        assertEquals("Fading out", sleepTimerText(SleepTimerState.Fading(0), 0))
        assertEquals("End of song", sleepTimerText(SleepTimerState.EndOfSong(1), 0))
        assertEquals("", sleepTimerText(SleepTimerState.Off, 0))
    }

    @Test
    fun toolLabelIsShortForEachTimerKind() {
        assertEquals("Sleep", sleepToolLabel(SleepTimerState.Off, 0))
        assertEquals("5:00", sleepToolLabel(SleepTimerState.Countdown(0), 300))
        assertEquals("Fading", sleepToolLabel(SleepTimerState.Fading(0), 0))
        assertEquals("Song end", sleepToolLabel(SleepTimerState.EndOfSong(1), 0))
    }
}
