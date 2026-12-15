package dev.letsmoe.drift.ui.screens.jam

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.JamRole
import dev.letsmoe.drift.core.model.JamState
import dev.letsmoe.drift.jam.JamController
import dev.letsmoe.drift.jam.jamPermissionsFor
import dev.letsmoe.drift.notifications.NotificationReason
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.components.DetailTopBar
import dev.letsmoe.drift.ui.components.rememberNotificationPermissionAsk
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.navigation.openSearchForJam

private const val MODE_IN_MS = 300
private const val MODE_OUT_MS = 140

/**
 * Jams: host one and let people in, join one nearby or with a code, and once in, see the shared
 * queue and add songs to it.
 */
@Composable
fun JamScreen() {
    val container = LocalAppContainer.current
    val controller = container.jamController
    val navController = LocalNavController.current
    val context = LocalContext.current
    val state by controller.state.collectAsStateWithLifecycle()
    val name by controller.name.collectAsStateWithLifecycle()
    val hostQueue by container.playerController.queue.collectAsStateWithLifecycle()
    val offsetMillis by controller.partyOffsetMillis.collectAsStateWithLifecycle()
    val withLocalNetwork = rememberLocalNetworkGate()
    val withNotifications = rememberNotificationPermissionAsk(NotificationReason.Jam)
    val beforeOpeningJam: (() -> Unit) -> Unit = { action -> withLocalNetwork { withNotifications(action) } }
    val partyActions = PartyActions(
        onPartyChange = controller::setParty,
        onTick = controller::requestTick,
        onOffsetChange = controller::setPartyOffset,
    )

    ShowJamErrors(controller)
    BrowseWhileIdle(controller, isIdle = state.role == JamRole.None, withLocalNetwork = withLocalNetwork)
    JoinPendingInvite(controller, beforeOpeningJam)

    Column(modifier = Modifier.fillMaxSize()) {
        DetailTopBar(title = "Jam", onBack = { navController.popBackStack() })
        AnimatedContent(
            targetState = state.role,
            transitionSpec = {
                (fadeIn(tween(MODE_IN_MS, easing = EmphasizedEasing)) + slideInVertically(tween(MODE_IN_MS, easing = EmphasizedEasing)) { height -> height / 12 }) togetherWith
                    fadeOut(tween(MODE_OUT_MS))
            },
            label = "jamMode",
            modifier = Modifier.fillMaxSize(),
        ) { role ->
            when (role) {
                JamRole.None -> JamIdleContent(
                    name = name,
                    nearby = state.nearby,
                    actions = JamIdleActions(
                        onHost = { beforeOpeningJam { controller.host() } },
                        onJoinNearby = { nearbyId -> beforeOpeningJam { controller.joinNearby(nearbyId) } },
                        onJoinCode = { code -> beforeOpeningJam { controller.join(code) } },
                        onNameChange = controller::setName,
                    ),
                )
                JamRole.Host -> JamHostContent(
                    state = state,
                    hostQueue = hostQueue,
                    offsetMillis = offsetMillis,
                    actions = JamHostActions(
                        onApprove = controller::approve,
                        onDecline = controller::decline,
                        onShare = { shareInvite(context, state) },
                        onEnd = controller::leave,
                    ),
                    partyActions = partyActions,
                )
                JamRole.Guest -> JamGuestContent(
                    state = state,
                    offsetMillis = offsetMillis,
                    actions = JamGuestActions(
                        onAddSongs = { navController.openSearchForJam() },
                        onLeave = controller::leave,
                    ),
                    partyActions = partyActions,
                )
            }
        }
    }
}

@Composable
private fun ShowJamErrors(controller: JamController) {
    val context = LocalContext.current
    LaunchedEffect(controller) {
        controller.errors.collect { message -> Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }
    }
}

// Nearby jams are searched for while nobody is in a jam and the page is open.
@Composable
private fun BrowseWhileIdle(controller: JamController, isIdle: Boolean, withLocalNetwork: (() -> Unit) -> Unit) {
    LaunchedEffect(isIdle) {
        if (isIdle) {
            withLocalNetwork { controller.startBrowsing() }
        } else {
            controller.stopBrowsing()
        }
    }
    DisposableEffect(controller) {
        onDispose { controller.stopBrowsing() }
    }
}

// A QR code scanned with the camera app opens the page with its code; the code holds the host's secret, so joining is one step.
@Composable
private fun JoinPendingInvite(controller: JamController, withLocalNetwork: (() -> Unit) -> Unit) {
    val invite by controller.pendingInvite.collectAsStateWithLifecycle()
    LaunchedEffect(invite) {
        val code = controller.takeInvite()
        if (code != null) {
            withLocalNetwork { controller.join(code) }
        }
    }
}

/**
 * Runs an action once the local network permission is settled. Android 17 asks before an app talks
 * to devices on the local network; before that nothing is needed. The action runs after the answer
 * either way: without the permission the core reports the failure itself.
 */
@Composable
private fun rememberLocalNetworkGate(): (() -> Unit) -> Unit {
    val context = LocalContext.current
    var waitingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val action = waitingAction
        waitingAction = null
        action?.invoke()
    }
    return { action ->
        val missing = jamPermissionsFor(Build.VERSION.SDK_INT).filter { permission -> !isGranted(context, permission) }
        if (missing.isEmpty()) {
            action()
        } else {
            waitingAction = action
            launcher.launch(missing.toTypedArray())
        }
    }
}

private fun isGranted(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

private fun shareInvite(context: Context, state: JamState) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, "Join my jam on Drift: ${state.qrText}\nCode: ${state.joinCode}")
    }
    context.startActivity(Intent.createChooser(send, "Share the jam"))
}
