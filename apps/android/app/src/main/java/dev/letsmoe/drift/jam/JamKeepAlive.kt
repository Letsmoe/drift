package dev.letsmoe.drift.jam

import dev.letsmoe.drift.core.model.JamState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keeps the process alive, holds the network awake and tells the user while a jam is open, so
 * switching apps or locking the phone does not end it. Implemented per platform.
 */
interface JamKeepAlive {
    fun start()

    fun stop()
}

/** Starts the [keepAlive] when a jam opens and stops it when the jam is over. */
class JamKeepAliveWatcher(
    private val state: StateFlow<JamState>,
    private val keepAlive: JamKeepAlive,
    private val scope: CoroutineScope,
) {
    fun start() {
        scope.launch {
            state.map { jamState -> jamState.needsKeepAlive }
                .distinctUntilChanged()
                .collect { needed -> follow(needed) }
        }
    }

    private fun follow(needed: Boolean) {
        if (needed) {
            keepAlive.start()
        } else {
            keepAlive.stop()
        }
    }
}
