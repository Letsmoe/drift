package dev.letsmoe.drift.ui.components

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult

/** Replaces any snackbar on screen with [message] and an Undo action; [onUndo] runs when it is tapped. */
suspend fun SnackbarHostState.showWithUndo(message: String, onUndo: suspend () -> Unit) {
    currentSnackbarData?.dismiss()
    val result = showSnackbar(message = message, actionLabel = "Undo", duration = SnackbarDuration.Short)
    if (result == SnackbarResult.ActionPerformed) {
        onUndo()
    }
}

/** Replaces any snackbar on screen with a plain [message]. */
suspend fun SnackbarHostState.showMessage(message: String) {
    currentSnackbarData?.dismiss()
    showSnackbar(message = message, duration = SnackbarDuration.Short)
}
