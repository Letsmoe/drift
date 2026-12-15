package dev.letsmoe.drift.ui.screens.hole

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.Hole
import dev.letsmoe.drift.hole.HOLE_EXTENSION_STEPS
import dev.letsmoe.drift.hole.adoptRemote
import dev.letsmoe.drift.hole.isHoleQueue
import dev.letsmoe.drift.hole.togglesInsteadOfPlaying
import dev.letsmoe.drift.player.PlayerController
import dev.letsmoe.drift.ui.describeError
import dev.letsmoe.drift.ui.screens.common.LoadState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val LOG_TAG = "RabbitHole"

/**
 * A rabbit hole: starts the chain at [artistId] and keeps it in sync with the core, which extends
 * the same hole through autoplay while the queue plays it.
 */
class RabbitHoleViewModel(
    private val core: DriftCore,
    private val playerController: PlayerController,
    private val artistId: String,
) : ViewModel() {
    private val mutableState = MutableStateFlow<LoadState<Hole>>(LoadState.Loading)
    val state: StateFlow<LoadState<Hole>> = mutableState.asStateFlow()

    private val mutableIsExtending = MutableStateFlow(false)

    /** True while more steps load at the end of the chain. */
    val isExtending: StateFlow<Boolean> = mutableIsExtending.asStateFlow()

    private val mutableSwitchingStep = MutableStateFlow<Int?>(null)

    /** The step whose branch is being swapped; the steps after it are about to be replaced. */
    val switchingStep: StateFlow<Int?> = mutableSwitchingStep.asStateFlow()

    private val mutableMessages = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** Failures to show as a toast; the chain on screen stays as it was. */
    val messages: SharedFlow<String> = mutableMessages.asSharedFlow()

    // A swapped branch is not in the queue yet, so the play button starts the chain again instead of pausing.
    private var hasChangedSincePlay = false

    init {
        start()
        followAutoplay()
    }

    fun retry() {
        mutableState.value = LoadState.Loading
        start()
    }

    private fun start() {
        viewModelScope.launch {
            try {
                mutableState.value = LoadState.Content(core.holeStart(artistId))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                mutableState.value = LoadState.Error(describeError(error))
            }
        }
    }

    /** Autoplay adds steps to the core's hole while the queue plays it; this picks them up. */
    private fun followAutoplay() {
        viewModelScope.launch {
            playerController.queue
                .map { queue -> queue.context to queue.entries.size }
                .distinctUntilChanged()
                .collect { (context, _) -> adoptAutoplayedSteps(context) }
        }
    }

    private suspend fun adoptAutoplayedSteps(queueContext: String) {
        val local = currentHole() ?: return
        if (!isHoleQueue(queueContext, local)) {
            return
        }
        try {
            mutableState.value = LoadState.Content(adoptRemote(local, core.holeState()))
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Log.w(LOG_TAG, "could not read the hole autoplay extended", error)
        }
    }

    private fun currentHole(): Hole? = (mutableState.value as? LoadState.Content)?.data

    /** Adds the next few steps to the end of the chain. Does nothing while one load is running. */
    fun extend() {
        val hole = currentHole() ?: return
        if (hole.ended || mutableIsExtending.value || mutableSwitchingStep.value != null) {
            return
        }
        mutableIsExtending.value = true
        viewModelScope.launch {
            try {
                mutableState.value = LoadState.Content(core.holeExtend(HOLE_EXTENSION_STEPS))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                mutableMessages.tryEmit(describeError(error))
            } finally {
                mutableIsExtending.value = false
            }
        }
    }

    /** Takes another artist at [stepIndex]; the chain after it is rebuilt from there. */
    fun choose(stepIndex: Int, candidateIndex: Int) {
        if (currentHole() == null || mutableSwitchingStep.value != null || mutableIsExtending.value) {
            return
        }
        mutableSwitchingStep.value = stepIndex
        viewModelScope.launch {
            try {
                mutableState.value = LoadState.Content(core.holeChoose(stepIndex, candidateIndex))
                hasChangedSincePlay = true
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                mutableMessages.tryEmit(describeError(error))
            } finally {
                mutableSwitchingStep.value = null
            }
        }
    }

    /** Plays the chain from [fromStep]; pauses or resumes instead when the queue already plays this hole. */
    fun play(fromStep: Int) {
        val hole = currentHole() ?: return
        val isPlayingThisHole = isHoleQueue(playerController.queue.value.context, hole)
        if (fromStep == 0 && isPlayingThisHole && !hasChangedSincePlay) {
            playerController.toggle()
            return
        }
        hasChangedSincePlay = false
        playerController.playHole(fromStep)
    }

    /** Plays the chain starting at song [trackIndex] of [stepIndex]; pauses or resumes when that song is the playing one. */
    fun playTrack(stepIndex: Int, trackIndex: Int) {
        val hole = currentHole() ?: return
        val tappedTrack = hole.steps.getOrNull(stepIndex)?.tracks?.getOrNull(trackIndex) ?: return
        val queue = playerController.queue.value
        val toggles = togglesInsteadOfPlaying(
            hole = hole,
            queueContext = queue.context,
            currentVideoId = queue.currentEntry?.track?.videoId,
            tappedVideoId = tappedTrack.videoId,
            hasChangedSincePlay = hasChangedSincePlay,
        )
        if (toggles) {
            playerController.toggle()
            return
        }
        hasChangedSincePlay = false
        playerController.playHole(stepIndex, trackIndex)
    }
}
