package dev.letsmoe.drift.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.DownloadPlace
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.components.SettingsSwitchRow
import dev.letsmoe.drift.ui.showToastOnFailure
import dev.letsmoe.drift.ui.theme.DriftTheme
import kotlinx.coroutines.launch

/** Chooses between the app's private folder and the shared Music folder; hidden where the device cannot offer the latter. */
@Composable
fun DownloadLocationRows() {
    val location = LocalAppContainer.current.downloadLocationState
    val status by location.status.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { location.refresh() }

    if (!status.publicAvailable) {
        return
    }
    SettingsSwitchRow(
        title = "Save downloads in the Music folder",
        description = MUSIC_FOLDER_DESCRIPTION,
        isChecked = status.place == DownloadPlace.Public,
        onCheckedChange = { saveInMusicFolder ->
            scope.launch {
                showToastOnFailure(context) { location.choose(placeFor(saveInMusicFolder)) }
            }
        },
    )
    MoveProgress(moveProgressText(status))
}

private fun placeFor(saveInMusicFolder: Boolean): DownloadPlace {
    if (saveInMusicFolder) {
        return DownloadPlace.Public
    }
    return DownloadPlace.Private
}

@Composable
private fun MoveProgress(text: String?) {
    if (text == null) {
        return
    }
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = DriftTheme.colors.textDim,
        )
    }
}
