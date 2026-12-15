package dev.letsmoe.drift.ui.components

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.letsmoe.drift.notifications.NotificationReason
import dev.letsmoe.drift.ui.LocalAppContainer

/**
 * Returns a function that runs an action once the notification permission is settled. When it is
 * missing and has not been asked for before, a short rationale comes first, then Android's prompt.
 * The action runs whatever the answer is, because foreground services work without the permission
 * and a refusal is remembered instead of asked again.
 */
@Composable
fun rememberNotificationPermissionAsk(reason: NotificationReason): (() -> Unit) -> Unit {
    val permission = LocalAppContainer.current.notificationPermission
    var waitingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showingRationale by remember { mutableStateOf(false) }

    fun finish() {
        val action = waitingAction
        waitingAction = null
        showingRationale = false
        action?.invoke()
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { finish() }

    if (showingRationale) {
        AlertDialog(
            onDismissRequest = {
                permission.markAsked()
                finish()
            },
            title = { Text("Show notifications?") },
            text = { Text(reason.rationale) },
            confirmButton = {
                TextButton(
                    onClick = {
                        permission.markAsked()
                        showingRationale = false
                        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    },
                ) { Text("Continue") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        permission.markAsked()
                        finish()
                    },
                ) { Text("Not now") }
            },
        )
    }

    return { action ->
        if (permission.shouldAsk()) {
            waitingAction = action
            showingRationale = true
        } else {
            action()
        }
    }
}
