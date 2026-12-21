package dev.letsmoe.drift.downloads

import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.DownloadLocationStatus
import dev.letsmoe.drift.core.model.DownloadPlace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val MOVE_POLL_MILLISECONDS = 800L

/**
 * Where downloads are kept (the app's own folder or the shared Music folder) and how far a move
 * between them has come. The core owns the choice and does the moving; this class reads it, and
 * while a move runs it reads it again until the move is done.
 */
class DownloadLocationState(
    private val core: DriftCore,
    private val scope: CoroutineScope,
) {
    private val mutableStatus = MutableStateFlow(DownloadLocationStatus())
    val status: StateFlow<DownloadLocationStatus> = mutableStatus.asStateFlow()

    private var followMove: Job? = null

    /** Reads the status; a settings screen calls this when it opens. */
    suspend fun refresh() {
        try {
            mutableStatus.value = core.downloadLocation()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            // The library did not open; the last status stays.
        }
        followMoveWhileRunning()
    }

    /** Keeps new downloads in [place] and moves the finished ones there. */
    suspend fun choose(place: DownloadPlace) {
        core.setDownloadLocation(place)
        refresh()
    }

    private fun followMoveWhileRunning() {
        val running = followMove
        if (!mutableStatus.value.moving || (running != null && running.isActive)) {
            return
        }
        followMove = scope.launch {
            while (mutableStatus.value.moving) {
                delay(MOVE_POLL_MILLISECONDS)
                refreshQuietly()
            }
        }
    }

    private suspend fun refreshQuietly() {
        try {
            mutableStatus.value = core.downloadLocation()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            mutableStatus.value = mutableStatus.value.copy(moving = false)
        }
    }
}
