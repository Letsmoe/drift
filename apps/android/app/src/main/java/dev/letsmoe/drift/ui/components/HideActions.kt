package dev.letsmoe.drift.ui.components

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.Artist
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.recommendations.HiddenState
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.LocalSnackbarHostState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Hides and unhides songs and artists and offers an undo in the app-wide snackbar. The snackbar
 * runs in the application scope, so it outlives the sheet or page that started it.
 */
class HideActions(
    private val hiddenState: HiddenState,
    private val snackbars: SnackbarHostState,
    private val scope: CoroutineScope,
) {
    fun hideSong(track: Track) {
        hiddenState.hideSong(track)
        scope.launch {
            snackbars.showWithUndo("Song hidden") { hiddenState.unhideSong(track.videoId) }
        }
    }

    fun unhideSong(track: Track) {
        hiddenState.unhideSong(track.videoId)
        scope.launch { snackbars.showMessage("Song back in your music") }
    }

    fun unhideArtist(artist: Artist) {
        hiddenState.unhideArtist(artist.id)
        scope.launch { snackbars.showMessage("${artist.name} back in your music") }
    }

    fun hideArtist(artist: Artist) {
        hiddenState.hideArtist(artist)
        scope.launch {
            snackbars.showWithUndo("${artist.name} hidden") { hiddenState.unhideArtist(artist.id) }
        }
    }
}

@Composable
fun rememberHideActions(): HideActions {
    val container = LocalAppContainer.current
    val snackbars = LocalSnackbarHostState.current
    return remember(container, snackbars) {
        HideActions(container.hiddenState, snackbars, container.applicationScope)
    }
}

/**
 * Whether a recommended track has left the screen: the user said "less like this" about it, or
 * hid its song or artist. Feed rows use it to collapse the track out of the list.
 */
@Composable
fun rememberIsDismissed(): (Track) -> Boolean {
    val container = LocalAppContainer.current
    val dismissedVideoIds by container.feedbackState.dismissedVideoIds.collectAsStateWithLifecycle()
    val hiddenItems by container.hiddenState.items.collectAsStateWithLifecycle()
    return { track -> track.videoId in dismissedVideoIds || hiddenItems.hides(track) }
}

/** Asks before hiding an artist, as it takes every song of theirs out of the app's choices. */
@Composable
fun ConfirmHideArtistDialog(artist: Artist, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        title = "Hide ${artist.name}?",
        message = "Their songs will not be recommended or played again, unless you pick one yourself. " +
            "You can undo this under Settings, Hidden.",
        confirmLabel = "Hide artist",
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}
