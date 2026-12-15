package dev.letsmoe.drift.ui.screens.importing

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.importing.ImportController
import dev.letsmoe.drift.importing.ImportState
import dev.letsmoe.drift.importing.ImportStep
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.LocalBottomOverlayPadding
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.components.DetailTopBar
import dev.letsmoe.drift.ui.navigation.openLocalPlaylist

private val ExportMimeTypes = arrayOf(
    "application/zip",
    "application/x-zip-compressed",
    "application/json",
    "text/csv",
    "text/comma-separated-values",
    "application/vnd.ms-excel",
    "application/octet-stream",
)

/** The import flow: choose a source, pick what to bring over, watch it run, read the summary. */
@Composable
fun ImportScreen() {
    val controller = LocalAppContainer.current.importController
    val navController = LocalNavController.current
    val state by controller.state.collectAsStateWithLifecycle()
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            controller.previewFile(uri.toString())
        }
    }
    val startAfterNotificationChoice = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        controller.start()
    }
    val syncAfterNotificationChoice = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        controller.syncNow()
    }
    val context = LocalContext.current

    fun leave() {
        controller.dismissFinished()
        navController.popBackStack()
    }

    fun startImport() {
        if (isNotificationPermissionMissing(context)) {
            startAfterNotificationChoice.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        controller.start()
    }

    BackHandler {
        when (state.step) {
            ImportStep.SignIn -> controller.closeSignIn()
            ImportStep.Loading, ImportStep.Preview -> controller.restart()
            else -> leave()
        }
    }

    val sourceActions = SourceActions(
        onSignIn = controller::openSignIn,
        onSyncNow = {
            if (isNotificationPermissionMissing(context)) {
                syncAfterNotificationChoice.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                controller.syncNow()
            }
        },
        onChooseAccountContent = controller::previewAccount,
        onSignOut = controller::signOut,
        onPreviewLink = controller::previewLink,
        onChooseFile = { filePicker.launch(ExportMimeTypes) },
    )

    Column(modifier = Modifier.fillMaxSize()) {
        DetailTopBar(title = "Import your library", onBack = ::leave)
        AnimatedContent(
            targetState = state,
            contentKey = { snapshot -> snapshot.step },
            transitionSpec = { importStepTransition() },
            label = "importStep",
            modifier = Modifier.fillMaxSize(),
        ) { snapshot ->
            ImportStepContent(
                state = snapshot,
                controller = controller,
                sourceActions = sourceActions,
                onImport = ::startImport,
                onLeave = ::leave,
                onOpenPlaylist = { playlistId ->
                    controller.dismissFinished()
                    navController.openLocalPlaylist(playlistId)
                },
            )
        }
    }
}

@Composable
private fun ImportStepContent(
    state: ImportState,
    controller: ImportController,
    sourceActions: SourceActions,
    onImport: () -> Unit,
    onLeave: () -> Unit,
    onOpenPlaylist: (String) -> Unit,
) {
    if (state.step == ImportStep.SignIn) {
        SignInStep(state = state, onPageChanged = controller::onSignInBrowserChanged)
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = LocalBottomOverlayPadding.current + 16.dp),
    ) {
        when (state.step) {
            ImportStep.Source -> sourceStep(state, sourceActions)
            ImportStep.Loading -> loadingStep()
            ImportStep.Preview -> previewStep(
                state = state,
                controller = controller,
                onBack = controller::restart,
                onImport = onImport,
                onSignInAgain = controller::openSignIn,
            )
            ImportStep.Running -> runningStep(state, onCancel = controller::cancel)
            ImportStep.Done -> doneStep(state = state, onOpenPlaylist = onOpenPlaylist, onDone = onLeave)
            ImportStep.SignIn -> Unit
        }
    }
}

// The foreground service runs without it, but its progress notification stays hidden.
private fun isNotificationPermissionMissing(context: android.content.Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        return false
    }
    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    return !granted
}
