package dev.letsmoe.drift.recommendations

import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.Steering
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * How recommendations lean: familiar to new and calm to energetic. [steering] is what the sliders
 * show; every change that reached the core is announced on [applied], so Home reloads its feed.
 * The core replaces the queue's upcoming autoplay entries itself.
 */
class SteeringState(
    private val core: DriftCore,
    private val scope: CoroutineScope,
) {
    private val mutableSteering = MutableStateFlow(Steering())
    val steering: StateFlow<Steering> = mutableSteering.asStateFlow()

    private val mutableApplied = MutableSharedFlow<Steering>(extraBufferCapacity = 1)

    /** Emits the steering each time the core took a change. */
    val applied: SharedFlow<Steering> = mutableApplied.asSharedFlow()

    private val mutableErrorMessage = MutableStateFlow("")
    val errorMessage: StateFlow<String> = mutableErrorMessage.asStateFlow()

    // Changes reach the core one after the other, so the last one made is the one stored.
    private val applyLock = Mutex()

    fun load() {
        scope.launch {
            try {
                mutableSteering.value = core.recommendationSteering()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                mutableErrorMessage.value = error.message ?: error.javaClass.simpleName
            }
        }
    }

    /** Takes [steering] at once and stores it; a rejected change is rolled back. */
    fun change(steering: Steering) {
        val previous = mutableSteering.value
        if (steering == previous) {
            return
        }
        mutableSteering.value = steering
        mutableErrorMessage.value = ""
        scope.launch { store(steering, previous) }
    }

    private suspend fun store(steering: Steering, previous: Steering) {
        applyLock.withLock {
            try {
                core.setRecommendationSteering(steering)
                mutableApplied.emit(steering)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                mutableErrorMessage.value = error.message ?: error.javaClass.simpleName
                if (mutableSteering.value == steering) {
                    mutableSteering.value = previous
                }
            }
        }
    }
}
