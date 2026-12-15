package dev.letsmoe.drift.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.SmartDownloadStatus
import dev.letsmoe.drift.downloads.DownloadsState
import dev.letsmoe.drift.downloads.SmartDownloadLimit
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.components.SettingsSection
import dev.letsmoe.drift.ui.components.SettingsSliderRow
import dev.letsmoe.drift.ui.components.SettingsSwitchRow
import dev.letsmoe.drift.ui.components.StorageBar
import dev.letsmoe.drift.ui.formatBytes
import dev.letsmoe.drift.ui.formatSongCount
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.showToastOnFailure
import dev.letsmoe.drift.ui.theme.DriftTheme
import kotlinx.coroutines.launch

private const val REVEAL_DURATION_MS = 320
private const val REVEAL_FADE_MS = 200

/** Keeps the most played songs and new likes offline on their own, within a storage limit. */
@Composable
fun SmartDownloadsSection() {
    val downloads = LocalAppContainer.current.downloadsState
    val status by downloads.smartStatus.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // The switch answers at once; the core confirms a moment later through the status.
    var requestedEnabled by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(Unit) { downloads.refreshSmart() }
    LaunchedEffect(status.enabled) { requestedEnabled = null }

    SettingsSection(title = "Smart downloads") {
        SettingsSwitchRow(
            title = "Keep my music offline",
            description = "Downloads your most played songs and new likes on their own, within the limit below.",
            isChecked = shownEnabled(status, requestedEnabled),
            onCheckedChange = { enabled ->
                requestedEnabled = enabled
                scope.launch {
                    showToastOnFailure(context) {
                        try {
                            downloads.setSmartDownloads(enabled)
                        } finally {
                            requestedEnabled = null
                        }
                    }
                }
            },
        )
        AnimatedVisibility(
            visible = shownEnabled(status, requestedEnabled),
            enter = expandVertically(tween(REVEAL_DURATION_MS, easing = EmphasizedEasing)) +
                fadeIn(tween(REVEAL_FADE_MS)),
            exit = shrinkVertically(tween(REVEAL_DURATION_MS, easing = EmphasizedEasing)) +
                fadeOut(tween(REVEAL_FADE_MS)),
        ) {
            SmartDownloadsControls(downloads = downloads, status = status)
        }
    }
}

private fun shownEnabled(status: SmartDownloadStatus, requestedEnabled: Boolean?): Boolean {
    if (requestedEnabled != null) {
        return requestedEnabled
    }
    return status.enabled
}

@Composable
private fun SmartDownloadsControls(downloads: DownloadsState, status: SmartDownloadStatus) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val storedSteps = SmartDownloadLimit.stepsForBytes(status.limitBytes)
    // While the thumb moves only the label follows; the core is asked once it is let go.
    var draggedSteps by remember { mutableStateOf<Int?>(null) }
    val shownSteps = shownSteps(storedSteps, draggedSteps)

    Column {
        SettingsSliderRow(
            title = "Storage limit",
            value = shownSteps,
            valueRange = SmartDownloadLimit.stepRange,
            valueLabel = SmartDownloadLimit.label(SmartDownloadLimit.megabytesForSteps(shownSteps)),
            onValueChange = { steps -> draggedSteps = steps },
            onValueChangeFinished = {
                val steps = shownSteps
                scope.launch {
                    showToastOnFailure(context) {
                        try {
                            downloads.setSmartDownloadLimit(SmartDownloadLimit.megabytesForSteps(steps))
                        } finally {
                            draggedSteps = null
                        }
                    }
                }
            },
        )
        SmartDownloadsUsage(status = status)
    }
}

private fun shownSteps(storedSteps: Int, draggedSteps: Int?): Int {
    if (draggedSteps != null) {
        return draggedSteps
    }
    return storedSteps
}

@Composable
private fun SmartDownloadsUsage(status: SmartDownloadStatus) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        StorageBar(fraction = status.usedFraction)
        Text(
            text = usageText(status),
            style = MaterialTheme.typography.bodySmall,
            color = DriftTheme.colors.textDim,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** "340 MB of 2 GB used • 12 songs". */
internal fun usageText(status: SmartDownloadStatus): String {
    val limit = SmartDownloadLimit.label(SmartDownloadLimit.megabytesForBytes(status.limitBytes))
    return "${formatBytes(status.usedBytes)} of $limit used • ${formatSongCount(status.doneCount)}"
}
