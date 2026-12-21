package dev.letsmoe.drift

import android.Manifest
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dev.letsmoe.drift.notifications.NotificationPermission
import dev.letsmoe.drift.releases.platform.EXTRA_OPEN_NEW_RELEASES
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.navigation.AppShell
import dev.letsmoe.drift.ui.player.rememberPlaybackAccent
import dev.letsmoe.drift.ui.theme.DriftAppTheme
import kotlinx.coroutines.launch

private const val TABLET_SMALLEST_WIDTH_DP = 600

class MainActivity : ComponentActivity() {
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        keepPhonesUpright()
        preferHighestRefreshRate()
        val container = (application as DriftApplication).container
        setContent {
            CompositionLocalProvider(LocalAppContainer provides container) {
                DriftAppTheme(accent = rememberPlaybackAccent()) {
                    AppShell()
                }
            }
        }
        askForNotificationsOnFirstPlay(container)
        offerJamInvite(intent, container)
        openNewReleasesFromNotification(intent, container)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val container = (application as DriftApplication).container
        offerJamInvite(intent, container)
        openNewReleasesFromNotification(intent, container)
    }

    // The new releases notification opens the page with all of them.
    private fun openNewReleasesFromNotification(intent: Intent?, container: AppContainer) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_NEW_RELEASES, false) == true) {
            intent.removeExtra(EXTRA_OPEN_NEW_RELEASES)
            container.releasesState.requestPage()
        }
    }

    // A camera app that scanned a jam's QR code opens us with its drift-jam:// link.
    private fun offerJamInvite(intent: Intent?, container: AppContainer) {
        val link = intent?.data?.toString()
        if (link != null) {
            container.jamController.offerInvite(link)
        }
    }

    // Phones are laid out for portrait only; tablets and unfolded foldables turn freely and get the
    // wide layout in landscape.
    private fun keepPhonesUpright() {
        if (resources.configuration.smallestScreenWidthDp < TABLET_SMALLEST_WIDTH_DP) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    // Ask for the display mode with the highest refresh rate at the current resolution (e.g. 120 Hz).
    private fun preferHighestRefreshRate() {
        val currentDisplay = ContextCompat.getDisplayOrDefault(this)
        val currentMode = currentDisplay.mode
        val fastestMode = currentDisplay.supportedModes
            .filter { mode ->
                mode.physicalWidth == currentMode.physicalWidth &&
                    mode.physicalHeight == currentMode.physicalHeight
            }
            .maxByOrNull { mode -> mode.refreshRate }
            ?: return
        val attributes = window.attributes
        attributes.preferredDisplayModeId = fastestMode.modeId
        window.attributes = attributes
    }

    // The media notification needs the permission on Android 13+; ask when playback first starts.
    private fun askForNotificationsOnFirstPlay(container: AppContainer) {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                container.playerController.playRequests.collect {
                    requestNotificationPermission(container.notificationPermission)
                }
            }
        }
    }

    private fun requestNotificationPermission(permission: NotificationPermission) {
        if (!permission.shouldAsk()) {
            return
        }
        permission.markAsked()
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
