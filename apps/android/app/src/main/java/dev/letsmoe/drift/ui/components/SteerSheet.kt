package dev.letsmoe.drift.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.Steering
import dev.letsmoe.drift.recommendations.STEERING_SLIDER_STEPS
import dev.letsmoe.drift.recommendations.SteeringAxis
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.theme.DriftTheme
import dev.letsmoe.drift.ui.theme.driftSliderColors

private val SizeSpring = spring<IntSize>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
private val FloatSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
private const val LABEL_FADE_MS = 120

/**
 * The Steer button: opens the [SteerSheet] when pressed. It is tinted in the accent color while
 * recommendations lean, so a steered feed is never a surprise.
 */
@Composable
fun SteerAction(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val steering by LocalAppContainer.current.steeringState.steering.collectAsStateWithLifecycle()
    val isLeaning = !steering.isNeutral
    val tint by animateColorAsState(
        targetValue = if (isLeaning) DriftTheme.colors.accent else MaterialTheme.colorScheme.onSurface,
        label = "steerActionTint",
    )
    val interactionSource = remember { MutableInteractionSource() }
    IconButton(onClick = onClick, interactionSource = interactionSource, modifier = modifier.pressScale(interactionSource)) {
        Icon(
            imageVector = DriftIcons.Steer.select(isLeaning),
            contentDescription = "Steer recommendations",
            tint = tint,
        )
    }
}

/**
 * Two sliders that bend what Home recommends and what autoplay picks next: familiar to new and
 * calm to energetic. The label under each slider previews the setting while it moves; the change is
 * stored when the finger lifts, and the feed and the queue then reload on their own.
 */
@Composable
fun SteerSheet(onDismiss: () -> Unit) {
    val steeringState = LocalAppContainer.current.steeringState
    val stored by steeringState.steering.collectAsStateWithLifecycle()
    val errorMessage by steeringState.errorMessage.collectAsStateWithLifecycle()
    var novelty by remember { mutableFloatStateOf(stored.novelty.toFloat()) }
    var energy by remember { mutableFloatStateOf(stored.energy.toFloat()) }
    val isLeaning = novelty != 0f || energy != 0f

    fun commit() {
        steeringState.change(Steering(novelty = novelty.toDouble(), energy = energy.toDouble()))
    }

    FloatingSheet(onDismiss = onDismiss) {
        Column(modifier = Modifier.animateContentSize(SizeSpring).padding(horizontal = 20.dp).padding(bottom = 12.dp)) {
            SteerHeader(isLeaning = isLeaning, onReset = {
                novelty = 0f
                energy = 0f
                commit()
            })
            SteerSlider(axis = SteeringAxis.Novelty, value = novelty, onValueChange = { novelty = it }, onValueChangeFinished = ::commit)
            SteerSlider(axis = SteeringAxis.Energy, value = energy, onValueChange = { energy = it }, onValueChangeFinished = ::commit)
            if (errorMessage.isNotEmpty()) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun SteerHeader(isLeaning: Boolean, onReset: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Steer", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Shapes Made for you, the rows and what autoplay picks next",
                style = MaterialTheme.typography.bodySmall,
                color = DriftTheme.colors.textMuted,
            )
        }
        AnimatedVisibility(
            visible = isLeaning,
            enter = expandVertically(SizeSpring) + fadeIn(FloatSpring),
            exit = shrinkVertically(SizeSpring) + fadeOut(FloatSpring),
        ) {
            TextButton(onClick = onReset) { Text("Reset") }
        }
    }
}

@Composable
private fun SteerSlider(
    axis: SteeringAxis,
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Column(modifier = Modifier.padding(top = 14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = axis.title, style = MaterialTheme.typography.bodyMedium)
            PreviewLabel(text = axis.label(value.toDouble()))
        }
        Slider(
            value = value,
            onValueChange = { changed ->
                if (changed != value) {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                }
                onValueChange(changed)
            },
            onValueChangeFinished = onValueChangeFinished,
            valueRange = -1f..1f,
            steps = STEERING_SLIDER_STEPS,
            colors = driftSliderColors(),
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            EndLabel(axis.negativeEndLabel)
            EndLabel(axis.positiveEndLabel)
        }
    }
}

@Composable
private fun PreviewLabel(text: String) {
    AnimatedContent(
        targetState = text,
        transitionSpec = { fadeIn(tween(LABEL_FADE_MS)) togetherWith fadeOut(tween(LABEL_FADE_MS)) },
        label = "steerPreviewLabel",
    ) { label ->
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = DriftTheme.colors.accent,
        )
    }
}

@Composable
private fun EndLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = DriftTheme.colors.textDim,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}
