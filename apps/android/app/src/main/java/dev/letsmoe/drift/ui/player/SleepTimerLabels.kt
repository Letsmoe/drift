package dev.letsmoe.drift.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.letsmoe.drift.playback.SleepTimer
import dev.letsmoe.drift.playback.SleepTimerPlanner
import dev.letsmoe.drift.playback.SleepTimerState
import kotlinx.coroutines.delay
import java.util.Locale

private const val SECONDS_PER_HOUR = 3600L
private const val SECONDS_PER_MINUTE = 60L
private const val CLOCK_REFRESH_MS = 250L

/** "4:07" or, from an hour up, "1:02:03". */
internal fun formatSleepRemaining(totalSeconds: Long): String {
    val seconds = totalSeconds.coerceAtLeast(0)
    val hours = seconds / SECONDS_PER_HOUR
    val minutes = (seconds % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE
    val restSeconds = seconds % SECONDS_PER_MINUTE
    if (hours > 0) {
        return String.format(Locale.US, "%d:%02d:%02d", hours, minutes, restSeconds)
    }
    return String.format(Locale.US, "%d:%02d", minutes, restSeconds)
}

/** Rounds up, so the countdown shows 0:01 until the last moment instead of 0:00 a second early. */
internal fun wholeSecondsLeft(remainingMs: Long): Long = (remainingMs + 999) / 1000

/** What the chip and the sheet header say for a timer. */
internal fun sleepTimerText(state: SleepTimerState, secondsLeft: Long): String {
    if (state is SleepTimerState.Countdown) {
        return formatSleepRemaining(secondsLeft)
    }
    if (state is SleepTimerState.Fading) {
        return "Fading out"
    }
    if (state is SleepTimerState.EndOfSong) {
        return "End of song"
    }
    return ""
}

/** The short label under the sleep tool on Now Playing: "Sleep" while off, else the time left in a few characters. */
internal fun sleepToolLabel(state: SleepTimerState, secondsLeft: Long): String {
    if (state is SleepTimerState.Countdown) {
        return formatSleepRemaining(secondsLeft)
    }
    if (state is SleepTimerState.Fading) {
        return "Fading"
    }
    if (state is SleepTimerState.EndOfSong) {
        return "Song end"
    }
    return "Sleep"
}

/** Whole seconds left on a timed timer, refreshed while it runs; 0 when there is no time to show. */
@Composable
internal fun rememberSleepSecondsLeft(timer: SleepTimer, state: SleepTimerState): Long {
    var secondsLeft by remember { mutableLongStateOf(0L) }
    LaunchedEffect(state) {
        while (true) {
            val remainingMs = SleepTimerPlanner.remainingMs(state, timer.nowMs())
            if (remainingMs == null) {
                secondsLeft = 0
                return@LaunchedEffect
            }
            secondsLeft = wholeSecondsLeft(remainingMs)
            delay(CLOCK_REFRESH_MS)
        }
    }
    return secondsLeft
}
