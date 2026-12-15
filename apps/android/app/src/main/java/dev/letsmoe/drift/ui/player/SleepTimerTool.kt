package dev.letsmoe.drift.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.player.NowPlayingTool
import dev.letsmoe.drift.playback.SleepTimerState
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.icons.DriftIcons

/**
 * The moon among the tools on Now Playing. It opens the sleep timer sheet; while a timer runs the
 * moon is filled and carries a dot, and a long press names the tool with the time left.
 */
@Composable
fun SleepTimerTool(modifier: Modifier = Modifier) {
    val timer = LocalAppContainer.current.sleepTimer
    val state by timer.state.collectAsStateWithLifecycle()
    var showSheet by remember { mutableStateOf(false) }
    val isActive = state !is SleepTimerState.Off
    val secondsLeft = rememberSleepSecondsLeft(timer, state)

    NowPlayingToolButton(
        icon = DriftIcons.Moon,
        isActive = isActive,
        contentDescription = NowPlayingTool.Sleep.label,
        tooltip = sleepToolTooltip(state, secondsLeft),
        onClick = { showSheet = true },
        modifier = modifier,
        showsBadge = isActive,
    )

    if (showSheet) {
        SleepTimerSheet(onDismiss = { showSheet = false })
    }
}
