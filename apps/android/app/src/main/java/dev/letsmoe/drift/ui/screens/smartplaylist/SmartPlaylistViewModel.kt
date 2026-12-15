package dev.letsmoe.drift.ui.screens.smartplaylist

import androidx.lifecycle.viewModelScope
import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.SmartPlaylistPage
import dev.letsmoe.drift.library.LibraryState
import dev.letsmoe.drift.ui.screens.common.RemoteViewModel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

class SmartPlaylistViewModel(
    core: DriftCore,
    val libraryState: LibraryState,
    private val playlistId: String,
) : RemoteViewModel<SmartPlaylistPage>({ core.smartPlaylist(playlistId) }) {
    init {
        // The page stays in the back stack under the rule editor, so it reads its songs again after an edit.
        viewModelScope.launch {
            libraryState.smartPlaylistRevision.drop(1).collect { refreshQuietly() }
        }
    }

    suspend fun delete() {
        libraryState.deleteSmartPlaylist(playlistId)
    }
}
