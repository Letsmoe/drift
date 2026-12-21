package dev.letsmoe.drift.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.lyrics.LRCLIB_PRIVACY_NOTE
import dev.letsmoe.drift.notifications.NotificationReason
import dev.letsmoe.drift.recommendations.describeHidden
import dev.letsmoe.drift.ui.components.rememberNotificationPermissionAsk
import dev.letsmoe.drift.settings.CrossfadeSeconds
import dev.letsmoe.drift.settings.SettingsStore
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.LocalBottomOverlayPadding
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.components.DetailTopBar
import dev.letsmoe.drift.ui.components.SettingsNavigationRow
import dev.letsmoe.drift.ui.components.SettingsSection
import dev.letsmoe.drift.ui.navigation.openEqualizer
import dev.letsmoe.drift.ui.navigation.openHidden
import dev.letsmoe.drift.ui.components.SettingsSliderRow
import dev.letsmoe.drift.ui.components.SettingsSwitchRow

/** App preferences. A feature adds its settings as rows in a section here. */
@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
    val settings = LocalAppContainer.current.settings
    val navController = LocalNavController.current

    Column(modifier = modifier.fillMaxSize()) {
        DetailTopBar(title = "Settings", onBack = { navController.popBackStack() })
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(bottom = LocalBottomOverlayPadding.current),
        ) {
            PlaybackSection(settings, onOpenEqualizer = navController::openEqualizer)
            LyricsSection(settings)
            DownloadsSection(settings)
            SmartDownloadsSection()
            RecommendationsSection(onOpenHidden = navController::openHidden)
            NotificationsSection(settings)
        }
    }
}

@Composable
private fun RecommendationsSection(onOpenHidden: () -> Unit) {
    val hiddenItems by LocalAppContainer.current.hiddenState.items.collectAsStateWithLifecycle()

    SettingsSection(title = "Recommendations") {
        SettingsNavigationRow(
            title = "Hidden",
            description = describeHidden(hiddenItems),
            onClick = onOpenHidden,
        )
    }
}

@Composable
private fun NotificationsSection(settings: SettingsStore) {
    val isEnabled by settings.newReleaseNotifications.collectAsStateWithLifecycle()
    val releasesState = LocalAppContainer.current.releasesState
    val askForPermission = rememberNotificationPermissionAsk(NotificationReason.NewReleases)

    SettingsSection(title = "Notifications") {
        SettingsSwitchRow(
            title = "New releases from artists you follow",
            description = "One notification when a followed or favourite artist puts out something new.",
            isChecked = isEnabled,
            onCheckedChange = { shouldEnable ->
                if (shouldEnable) {
                    askForPermission {
                        releasesState.holdBackExistingAnnouncements()
                        settings.setNewReleaseNotifications(true)
                    }
                } else {
                    settings.setNewReleaseNotifications(false)
                }
            },
        )
    }
}

@Composable
private fun LyricsSection(settings: SettingsStore) {
    val allowLrclibLyrics by settings.allowLrclibLyrics.collectAsStateWithLifecycle()

    SettingsSection(title = "Lyrics") {
        SettingsSwitchRow(
            title = "Find synced lyrics on LRCLIB",
            description = LRCLIB_PRIVACY_NOTE,
            isChecked = allowLrclibLyrics,
            onCheckedChange = settings::setAllowLrclibLyrics,
        )
    }
}

@Composable
private fun PlaybackSection(settings: SettingsStore, onOpenEqualizer: () -> Unit) {
    val crossfadeEnabled by settings.crossfadeEnabled.collectAsStateWithLifecycle()
    val crossfadeSeconds by settings.crossfadeSeconds.collectAsStateWithLifecycle()
    val normalizeVolume by settings.normalizeVolume.collectAsStateWithLifecycle()
    val equalizer by settings.equalizer.collectAsStateWithLifecycle()

    val dataSaver by settings.dataSaver.collectAsStateWithLifecycle()

    SettingsSection(title = "Playback") {
        SettingsSwitchRow(
            title = "Data saver",
            description = "Lower audio quality, no previews' extra lookups, less buffering. For mobile data.",
            isChecked = dataSaver,
            onCheckedChange = settings::setDataSaver,
        )
        SettingsSwitchRow(
            title = "Even out volume",
            description = "Quiet and loud songs play at about the same level. Songs YouTube has no loudness for are left as they are.",
            isChecked = normalizeVolume,
            onCheckedChange = settings::setNormalizeVolume,
        )
        SettingsNavigationRow(
            title = "Equaliser",
            description = equalizer.describe(),
            onClick = onOpenEqualizer,
        )
        SettingsSwitchRow(
            title = "Smooth transitions",
            description = "The next song fades in while the current one fades out.",
            isChecked = crossfadeEnabled,
            onCheckedChange = settings::setCrossfadeEnabled,
        )
        if (crossfadeEnabled) {
            SettingsSliderRow(
                title = "Crossfade length",
                value = crossfadeSeconds,
                valueRange = CrossfadeSeconds.MIN..CrossfadeSeconds.MAX,
                valueLabel = "$crossfadeSeconds s",
                onValueChange = settings::setCrossfadeSeconds,
            )
        }
    }
}

@Composable
private fun DownloadsSection(settings: SettingsStore) {
    val downloadOnlyOnWifi by settings.downloadOnlyOnWifi.collectAsStateWithLifecycle()

    SettingsSection(title = "Downloads") {
        SettingsSwitchRow(
            title = "Download only on Wi-Fi",
            description = "Downloads wait until you are on Wi-Fi.",
            isChecked = downloadOnlyOnWifi,
            onCheckedChange = settings::setDownloadOnlyOnWifi,
        )
        DownloadLocationRows()
    }
}
