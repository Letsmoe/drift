package dev.letsmoe.drift.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.playback.SleepTimer
import dev.letsmoe.drift.playback.SleepTimerState
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.components.ActionRow
import dev.letsmoe.drift.ui.components.FloatingSheet
import dev.letsmoe.drift.ui.components.SheetDivider
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.theme.DriftTheme
import dev.letsmoe.drift.ui.theme.driftSliderColors

private val PRESET_MINUTES = listOf(5, 15, 30, 45, 60)
private const val CUSTOM_MINUTES_MIN = 1
private const val CUSTOM_MINUTES_MAX = 180
private const val CUSTOM_MINUTES_DEFAULT = 20

private val SizeSpring = spring<IntSize>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
private val FloatSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)

/**
 * Sleep timer options: 5 to 60 minutes, a custom length and the end of the current song. While a
 * timer runs, the top of the sheet shows what is left and offers +5 min and turning it off.
 */
@Composable
fun SleepTimerSheet(onDismiss: () -> Unit) {
    val container = LocalAppContainer.current
    val timer = container.sleepTimer
    val state by timer.state.collectAsStateWithLifecycle()
    val secondsLeft = rememberSleepSecondsLeft(timer, state)
    val haptics = LocalHapticFeedback.current

    FloatingSheet(onDismiss = onDismiss) { dismiss ->
        Column(modifier = Modifier.animateContentSize(SizeSpring)) {
            SleepTimerHeader(state = state, secondsLeft = secondsLeft)
            AnimatedVisibility(
                visible = state !is SleepTimerState.Off,
                enter = expandVertically(SizeSpring) + fadeIn(FloatSpring),
                exit = shrinkVertically(SizeSpring) + fadeOut(FloatSpring),
            ) {
                RunningTimerActions(
                    state = state,
                    onExtend = timer::extend,
                    onTurnOff = {
                        timer.cancel()
                        dismiss()
                    },
                )
            }
            SheetDivider()
            for (minutes in PRESET_MINUTES) {
                ActionRow(DriftIcons.Clock, "$minutes minutes", {
                    haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                    timer.startCountdown(minutes)
                    dismiss()
                })
            }
            ActionRow(DriftIcons.MusicNote, "End of this song", {
                haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                timer.startEndOfSong(container.playerController.currentEntry.value?.id)
                dismiss()
            })
            CustomDuration(timer = timer, onStarted = dismiss)
        }
    }
}

@Composable
private fun SleepTimerHeader(state: SleepTimerState, secondsLeft: Long) {
    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
        Text("Sleep timer", style = MaterialTheme.typography.titleMedium)
        Text(
            text = headerSubtitle(state, secondsLeft),
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = DriftTheme.colors.textMuted,
        )
    }
}

private fun headerSubtitle(state: SleepTimerState, secondsLeft: Long): String {
    if (state is SleepTimerState.Countdown) {
        return "Playback fades out in " + formatSleepRemaining(secondsLeft)
    }
    if (state is SleepTimerState.Fading) {
        return "Fading out"
    }
    if (state is SleepTimerState.EndOfSong) {
        return "Playback stops when this song ends"
    }
    return "Stop playback after a while, with a gentle fade out"
}

@Composable
private fun RunningTimerActions(state: SleepTimerState, onExtend: () -> Unit, onTurnOff: () -> Unit) {
    val canExtend = state is SleepTimerState.Countdown || state is SleepTimerState.Fading
    Row(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (canExtend) {
            SheetPill(label = "+5 min", onClick = onExtend, isAccent = true)
        }
        SheetPill(label = "Turn off", onClick = onTurnOff, isAccent = false)
    }
}

@Composable
private fun SheetPill(label: String, onClick: () -> Unit, isAccent: Boolean) {
    var background = DriftTheme.colors.surfaceRaised
    var textColor = MaterialTheme.colorScheme.onSurface
    if (isAccent) {
        background = MaterialTheme.colorScheme.primary
        textColor = MaterialTheme.colorScheme.onPrimary
    }
    Box(
        modifier = Modifier
            .height(36.dp)
            .pressScaleClickable(onClick = onClick)
            .clip(CircleShape)
            .background(background)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = label, style = MaterialTheme.typography.labelLarge, color = textColor)
    }
}

@Composable
private fun CustomDuration(timer: SleepTimer, onStarted: () -> Unit) {
    var minutes by remember { mutableFloatStateOf(CUSTOM_MINUTES_DEFAULT.toFloat()) }
    val wholeMinutes = minutes.toInt()
    val haptics = LocalHapticFeedback.current

    Column(modifier = Modifier.padding(horizontal = 20.dp).padding(top = 6.dp, bottom = 10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text("Custom", style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = formatCustomMinutes(wholeMinutes),
                    style = MaterialTheme.typography.bodySmall,
                    color = DriftTheme.colors.textMuted,
                )
            }
            SheetPill(
                label = "Start",
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                    timer.startCountdown(wholeMinutes)
                    onStarted()
                },
                isAccent = true,
            )
        }
        Slider(
            value = minutes,
            onValueChange = { value -> minutes = value },
            valueRange = CUSTOM_MINUTES_MIN.toFloat()..CUSTOM_MINUTES_MAX.toFloat(),
            colors = driftSliderColors(),
        )
    }
}

internal fun formatCustomMinutes(minutes: Int): String {
    if (minutes == 1) {
        return "1 minute"
    }
    if (minutes < 60) {
        return "$minutes minutes"
    }
    val hours = minutes / 60
    val rest = minutes % 60
    if (rest == 0) {
        return "$hours h"
    }
    return "$hours h $rest min"
}
