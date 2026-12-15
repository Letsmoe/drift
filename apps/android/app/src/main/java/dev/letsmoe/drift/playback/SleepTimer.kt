package dev.letsmoe.drift.playback

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val MS_PER_MINUTE = 60_000L

/**
 * The sleep timer's state, shared by the UI (which sets and shows it) and the playback service
 * (which runs it, see [SleepTimerRunner]). Everything is decided in [SleepTimerPlanner]; this
 * class only holds the state and the clock. Used from the main thread.
 */
class SleepTimer(private val clock: () -> Long = SystemClock::elapsedRealtime) {
    private val mutableState = MutableStateFlow<SleepTimerState>(SleepTimerState.Off)
    val state: StateFlow<SleepTimerState> = mutableState.asStateFlow()

    /** The monotonic time all timer states are measured on. */
    fun nowMs(): Long = clock()

    fun startCountdown(minutes: Int) {
        mutableState.value = SleepTimerPlanner.startCountdown(clock(), minutes * MS_PER_MINUTE)
    }

    fun startEndOfSong(currentEntryId: Long?) {
        mutableState.value = SleepTimerPlanner.startEndOfSong(currentEntryId)
    }

    fun extend() {
        mutableState.value = SleepTimerPlanner.extend(mutableState.value, clock(), SLEEP_EXTEND_MS)
    }

    fun cancel() {
        mutableState.value = SleepTimerState.Off
    }

    /** Called by the runner with the state it got from [SleepTimerPlanner.tick]. */
    internal fun replace(newState: SleepTimerState) {
        mutableState.value = newState
    }

    /** True while the timer waits for the current song to end, so the next song must not be prepared. */
    fun isWaitingForSongEnd(): Boolean = SleepTimerPlanner.stopsAfterSong(mutableState.value)

    /** Ends an end-of-song timer; returns true when a song that just ended was the one it waited for. */
    fun consumeSongEnd(): Boolean {
        if (!isWaitingForSongEnd()) {
            return false
        }
        mutableState.value = SleepTimerState.Off
        return true
    }

    /** The factor the player's volume is scaled by right now (below 1 only while fading out). */
    fun volumeFactor(): Float = SleepTimerPlanner.volumeFactor(mutableState.value, clock())
}
