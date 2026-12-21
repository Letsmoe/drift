package dev.letsmoe.drift.playback

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/** Playback facts the service shares with the UI, which cannot be read from the MediaController. */
class PlaybackEvents {
    private val mutableErrorMessage = MutableStateFlow("")

    /** Empty when playback is fine. */
    val errorMessage: StateFlow<String> = mutableErrorMessage.asStateFlow()

    private val mutableNotices = MutableSharedFlow<String>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** One-off messages for the user, such as a song that was skipped; the app shows them in a snackbar. */
    val notices: SharedFlow<String> = mutableNotices.asSharedFlow()

    fun reportError(message: String) {
        mutableErrorMessage.value = message
    }

    fun clearError() {
        mutableErrorMessage.value = ""
    }

    fun notify(message: String) {
        mutableNotices.tryEmit(message)
    }
}
