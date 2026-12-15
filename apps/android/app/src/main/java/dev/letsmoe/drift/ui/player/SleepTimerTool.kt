package dev.letsmoe.drift.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.playback.SleepTimerState
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.icons.DriftIcons

private val FloatSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
private val OffsetSpring = spring<IntOffset>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)

/**
 * The moon among the tools on Now Playing. It opens the sleep timer sheet; while a timer runs it
 * turns accent colored and its label shows the remaining time (or "Song end").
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
        contentDescription = "Sleep timer",
        onClick = { showSheet = true },
        modifier = modifier,
    ) { color ->
        SleepToolLabel(state = state, secondsLeft = secondsLeft, color = color)
    }

    if (showSheet) {
        SleepTimerSheet(onDismiss = { showSheet = false })
    }
}

private enum class SleepToolKind {
    Off,
    Countdown,
    Fading,
    EndOfSong,
    ;

    fun label(secondsLeft: Long): String {
        val state = when (this) {
            Off -> SleepTimerState.Off
            Countdown -> SleepTimerState.Countdown(0)
            Fading -> SleepTimerState.Fading(0)
            EndOfSong -> SleepTimerState.EndOfSong(0)
        }
        return sleepToolLabel(state, secondsLeft)
    }

    companion object {
        fun of(state: SleepTimerState): SleepToolKind = when (state) {
            is SleepTimerState.Countdown -> Countdown
            is SleepTimerState.Fading -> Fading
            is SleepTimerState.EndOfSong -> EndOfSong
            SleepTimerState.Off -> Off
        }
    }
}

// The text rolls when the timer changes kind (off to countdown, countdown to fading), not every second.
@Composable
private fun SleepToolLabel(state: SleepTimerState, secondsLeft: Long, color: Color) {
    AnimatedContent(
        targetState = SleepToolKind.of(state),
        transitionSpec = {
            (slideInVertically(OffsetSpring) { height -> height / 2 } + fadeIn(FloatSpring)) togetherWith
                (slideOutVertically(OffsetSpring) { height -> -height / 2 } + fadeOut(FloatSpring))
        },
        label = "sleepToolLabel",
    ) { kind ->
        NowPlayingToolLabel(text = kind.label(secondsLeft), color = color, hasTabularNumbers = true)
    }
}
