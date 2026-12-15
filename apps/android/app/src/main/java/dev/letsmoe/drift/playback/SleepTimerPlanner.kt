package dev.letsmoe.drift.playback

import kotlin.math.PI
import kotlin.math.cos

/** How long the volume takes to fade to silence once a timed sleep timer runs out. */
const val SLEEP_FADE_MS = 15_000L

/** How much time the "+5 min" action adds. */
const val SLEEP_EXTEND_MS = 5 * 60_000L

/** Where a sleep timer stands. Times are on one monotonic clock, in milliseconds. */
sealed interface SleepTimerState {
    data object Off : SleepTimerState

    /** Playback keeps going until [endsAtMs], then fades out. */
    data class Countdown(val endsAtMs: Long) : SleepTimerState

    /** The countdown ran out; the volume goes down from [startedAtMs] and playback then pauses. */
    data class Fading(val startedAtMs: Long) : SleepTimerState

    /** Playback pauses when the song with [entryId] ends. */
    data class EndOfSong(val entryId: Long) : SleepTimerState
}

/** What the playback service has to do after a tick. */
enum class SleepTimerAction { None, Pause }

data class SleepTimerTick(val state: SleepTimerState, val action: SleepTimerAction)

/** What the planner needs to know about playback at one moment. */
data class SleepTimerSituation(
    val nowMs: Long,
    val isPlaying: Boolean,
    val currentEntryId: Long?,
)

/** The sleep timer decisions, with no player or clock types so they can be unit tested. */
object SleepTimerPlanner {
    fun startCountdown(nowMs: Long, durationMs: Long): SleepTimerState =
        SleepTimerState.Countdown(nowMs + durationMs)

    fun startEndOfSong(currentEntryId: Long?): SleepTimerState {
        if (currentEntryId == null) {
            return SleepTimerState.Off
        }
        return SleepTimerState.EndOfSong(currentEntryId)
    }

    /** Adds time to a running countdown; one that is already fading starts over from now. */
    fun extend(state: SleepTimerState, nowMs: Long, extraMs: Long): SleepTimerState {
        if (state is SleepTimerState.Countdown) {
            return SleepTimerState.Countdown(state.endsAtMs + extraMs)
        }
        if (state is SleepTimerState.Fading) {
            return SleepTimerState.Countdown(nowMs + extraMs)
        }
        return state
    }

    /** Time left on a timed timer (zero while fading); null when there is no time to show. */
    fun remainingMs(state: SleepTimerState, nowMs: Long): Long? {
        if (state is SleepTimerState.Countdown) {
            return (state.endsAtMs - nowMs).coerceAtLeast(0)
        }
        if (state is SleepTimerState.Fading) {
            return 0
        }
        return null
    }

    /** Volume factor from 1 down to 0 over the fade; 1 whenever the timer is not fading. */
    fun volumeFactor(state: SleepTimerState, nowMs: Long): Float {
        if (state !is SleepTimerState.Fading) {
            return 1f
        }
        val progress = ((nowMs - state.startedAtMs).toFloat() / SLEEP_FADE_MS).coerceIn(0f, 1f)
        // Cosine ease: the volume leaves full level gently and arrives at silence gently.
        return (1f + cos(progress * PI.toFloat())) / 2f
    }

    /** Moves a timer on with the clock. A timer nobody can hear any more is dropped instead of fading. */
    fun tick(state: SleepTimerState, situation: SleepTimerSituation): SleepTimerTick {
        if (state is SleepTimerState.Countdown) {
            return tickCountdown(state, situation)
        }
        if (state is SleepTimerState.Fading) {
            return tickFading(state, situation)
        }
        if (state is SleepTimerState.EndOfSong) {
            return tickEndOfSong(state, situation)
        }
        return SleepTimerTick(state, SleepTimerAction.None)
    }

    private fun tickCountdown(state: SleepTimerState.Countdown, situation: SleepTimerSituation): SleepTimerTick {
        if (situation.nowMs < state.endsAtMs) {
            return SleepTimerTick(state, SleepTimerAction.None)
        }
        if (!situation.isPlaying) {
            return SleepTimerTick(SleepTimerState.Off, SleepTimerAction.None)
        }
        return SleepTimerTick(SleepTimerState.Fading(situation.nowMs), SleepTimerAction.None)
    }

    private fun tickFading(state: SleepTimerState.Fading, situation: SleepTimerSituation): SleepTimerTick {
        if (!situation.isPlaying) {
            return SleepTimerTick(SleepTimerState.Off, SleepTimerAction.None)
        }
        if (situation.nowMs - state.startedAtMs >= SLEEP_FADE_MS) {
            return SleepTimerTick(SleepTimerState.Off, SleepTimerAction.Pause)
        }
        return SleepTimerTick(state, SleepTimerAction.None)
    }

    // Skipping to another song moves "this song" along; an empty queue ends the timer.
    private fun tickEndOfSong(state: SleepTimerState.EndOfSong, situation: SleepTimerSituation): SleepTimerTick {
        val currentEntryId = situation.currentEntryId
        if (currentEntryId == null) {
            return SleepTimerTick(SleepTimerState.Off, SleepTimerAction.None)
        }
        if (currentEntryId != state.entryId) {
            return SleepTimerTick(SleepTimerState.EndOfSong(currentEntryId), SleepTimerAction.None)
        }
        return SleepTimerTick(state, SleepTimerAction.None)
    }

    /** True when the song that just ended is the one the timer waits for, so nothing may play after it. */
    fun stopsAfterSong(state: SleepTimerState): Boolean = state is SleepTimerState.EndOfSong

    /**
     * Where the queue rests after an end-of-song stop: on the next entry when the queue moved to a
     * different one, otherwise (end of queue, repeat one) on the song that ended.
     */
    fun restsOnNextEntry(endedEntryId: Long?, queueMoved: Boolean, newEntryId: Long?): Boolean {
        if (!queueMoved || newEntryId == null) {
            return false
        }
        return newEntryId != endedEntryId
    }
}
