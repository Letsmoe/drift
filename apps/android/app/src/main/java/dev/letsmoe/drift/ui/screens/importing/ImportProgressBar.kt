package dev.letsmoe.drift.ui.screens.importing

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import dev.letsmoe.drift.importing.ImportState
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing

private const val PROGRESS_GLIDE_MS = 500

/** The running import's bar: indeterminate until the core knows the total, then gliding between counts. */
@Composable
internal fun ImportProgressBar(state: ImportState, modifier: Modifier = Modifier) {
    val progress = state.progress
    if (progress == null || progress.total == 0) {
        LinearProgressIndicator(modifier = modifier.fillMaxWidth())
        return
    }
    val glidingFraction by animateFloatAsState(
        targetValue = state.progressFraction,
        animationSpec = tween(PROGRESS_GLIDE_MS, easing = EmphasizedEasing),
        label = "importProgress",
    )
    LinearProgressIndicator(progress = { glidingFraction }, modifier = modifier.fillMaxWidth())
}
