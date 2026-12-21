package dev.letsmoe.drift.unavailable

import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.Item
import dev.letsmoe.drift.core.model.ItemKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Whether [this] is a song YouTube refuses to play here; the queue only skips songs, never episodes. */
fun Item.isUnavailableIn(videoIds: Set<String>): Boolean {
    if (kind != ItemKind.Song) {
        return false
    }
    return id in videoIds
}

/**
 * The videos YouTube refuses to play for this viewer. Screens read [videoIds] to dim such songs
 * and mark them; the core decides what is unavailable and tells the app whenever the set changes.
 */
class UnavailableState(
    private val readVideoIds: suspend () -> List<String>,
    private val listenForChanges: ((List<String>) -> Unit) -> Unit,
    private val scope: CoroutineScope,
) {
    constructor(core: DriftCore, scope: CoroutineScope) : this(core::unavailableVideoIds, core::listenToUnavailable, scope)

    private val mutableVideoIds = MutableStateFlow<Set<String>>(emptySet())
    val videoIds: StateFlow<Set<String>> = mutableVideoIds.asStateFlow()

    /** Listens for changes first, so a change between the first read and the listener is not lost. */
    fun start() {
        listenForChanges { videoIds -> update(videoIds) }
        scope.launch {
            try {
                update(readVideoIds())
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                // Without the set nothing is marked; the queue still skips what the core knows.
            }
        }
    }

    /** Replaces the set with what the core reports. */
    fun update(videoIds: List<String>) {
        mutableVideoIds.value = videoIds.toSet()
    }
}
