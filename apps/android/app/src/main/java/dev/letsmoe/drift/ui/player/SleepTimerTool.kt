package dev.letsmoe.drift.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.playback.SleepTimerState
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.icons.DriftIcons

// Same feel as the press scale: quick, no bounce.
private val FloatSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
private val SizeSpring = spring<IntSize>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
private val OffsetSpring = spring<IntOffset>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
private const val ACTIVE_BACKGROUND_ALPHA = 0.16f

/**
 * The moon on Now Playing. It opens the sleep timer sheet; while a timer runs it grows into a
 * chip with the remaining time (or "End of song") and turns accent colored.
 */
@Composable
fun SleepTimerButton() {
    val timer = LocalAppContainer.current.sleepTimer
    val state by timer.state.collectAsStateWithLifecycle()
    var showSheet by remember { mutableStateOf(false) }
    val isActive = state !is SleepTimerState.Off
    val secondsLeft = rememberSleepSecondsLeft(timer, state)
    // The chip keeps showing the last timer while it shrinks away.
    var lastActiveState by remember { mutableStateOf(state) }
    LaunchedEffect(state) {
        if (state !is SleepTimerState.Off) {
            lastActiveState = state
        }
    }
    val accent = MaterialTheme.colorScheme.primary
    val backgroundColor by animateColorAsState(
        targetValue = if (isActive) accent.copy(alpha = ACTIVE_BACKGROUND_ALPHA) else Color.Transparent,
        label = "sleepChipBackground",
    )
    val contentColor by animateColorAsState(
        targetValue = if (isActive) accent else MaterialTheme.colorScheme.onSurface,
        label = "sleepChipContent",
    )

    Row(
        modifier = Modifier
            .height(40.dp)
            .pressScaleClickable(onClick = { showSheet = true })
            .clip(CircleShape)
            .background(backgroundColor)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = DriftIcons.Moon.select(isActive),
            contentDescription = "Sleep timer",
            tint = contentColor,
            modifier = Modifier.size(24.dp),
        )
        AnimatedVisibility(
            visible = isActive,
            enter = expandHorizontally(SizeSpring) + fadeIn(FloatSpring),
            exit = shrinkHorizontally(SizeSpring) + fadeOut(FloatSpring),
        ) {
            ChipLabel(state = lastActiveState, secondsLeft = secondsLeft, color = contentColor)
        }
    }

    if (showSheet) {
        SleepTimerSheet(onDismiss = { showSheet = false })
    }
}

private enum class ChipKind {
    Countdown,
    Fading,
    EndOfSong,
    Off,
    ;

    fun text(secondsLeft: Long): String {
        val state = when (this) {
            Countdown -> SleepTimerState.Countdown(0)
            Fading -> SleepTimerState.Fading(0)
            EndOfSong -> SleepTimerState.EndOfSong(0)
            Off -> SleepTimerState.Off
        }
        return sleepTimerText(state, secondsLeft)
    }

    companion object {
        fun of(state: SleepTimerState): ChipKind = when (state) {
            is SleepTimerState.Countdown -> Countdown
            is SleepTimerState.Fading -> Fading
            is SleepTimerState.EndOfSong -> EndOfSong
            SleepTimerState.Off -> Off
        }
    }
}

// The text rolls when the timer changes kind (countdown to fading, for instance), not every second.
@Composable
private fun ChipLabel(state: SleepTimerState, secondsLeft: Long, color: Color) {
    AnimatedContent(
        targetState = ChipKind.of(state),
        transitionSpec = {
            (slideInVertically(OffsetSpring) { height -> height / 2 } + fadeIn(FloatSpring)) togetherWith
                (slideOutVertically(OffsetSpring) { height -> -height / 2 } + fadeOut(FloatSpring))
        },
        label = "sleepChipLabel",
    ) { kind ->
        Text(
            text = kind.text(secondsLeft),
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            color = color,
            maxLines = 1,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}
