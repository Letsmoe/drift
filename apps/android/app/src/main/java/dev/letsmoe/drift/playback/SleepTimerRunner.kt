package dev.letsmoe.drift.playback

import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import dev.letsmoe.drift.core.DriftCore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private const val TICK_MS = 100L

/**
 * Runs the sleep timer inside the playback service, so it keeps going with the app in the
 * background and the screen off: it moves the timer on with the clock, fades the volume and
 * pauses when the fade is over. The end-of-song stop is done by [QueuePlaybackDriver], which sees
 * the song end.
 */
class SleepTimerRunner(
    private val timer: SleepTimer,
    private val player: ExoPlayer,
    private val core: DriftCore,
    private val crossfader: Crossfader,
    private val scope: CoroutineScope,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun start() {
        scope.launch {
            timer.state.collectLatest { state ->
                crossfader.applyOutputGain()
                if (state !is SleepTimerState.Off) {
                    tickWhileActive()
                }
            }
        }
    }

    private suspend fun tickWhileActive() {
        while (true) {
            delay(TICK_MS)
            step()
        }
    }

    private fun step() {
        val state = timer.state.value
        val tick = SleepTimerPlanner.tick(state, describeSituation())
        if (tick.state != state) {
            timer.replace(tick.state)
        }
        if (tick.action == SleepTimerAction.Pause) {
            pausePlayback()
        }
        crossfader.applyOutputGain()
    }

    private fun describeSituation() = SleepTimerSituation(
        nowMs = timer.nowMs(),
        isPlaying = isAudible(),
        currentEntryId = core.queueState.value.currentEntry?.id,
    )

    // Buffering counts: the song is about to be heard.
    private fun isAudible(): Boolean {
        if (!player.playWhenReady) {
            return false
        }
        return player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING
    }

    private fun pausePlayback() {
        crossfader.finish()
        player.pause()
    }
}
