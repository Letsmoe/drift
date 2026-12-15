package dev.letsmoe.drift.ui.screens.era

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.era.eraLabel
import dev.letsmoe.drift.ui.components.pressScale
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.theme.Canvas
import dev.letsmoe.drift.ui.theme.DriftTheme
import kotlinx.coroutines.delay

private const val CHIP_PRESSED_SCALE = 0.94f
private const val COLOR_MS = 220
private const val ENTER_MS = 320
private const val ENTER_STAGGER_MS = 45
private const val MAX_ENTER_DELAY_MS = 360
private const val ENTER_START_SCALE = 0.88f
private const val PULSE_MS = 650
private const val PULSE_LOW_ALPHA = 0.55f
private const val ENTER_RISE_DP = 10

/**
 * Chips for choosing a decade: they rise in one after another, the one that was chosen turns
 * light, and the one being started pulses until the radio plays.
 */
@Composable
fun DecadeChips(
    decades: List<Int>,
    selectedDecade: Int?,
    startingDecade: Int?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for ((index, decade) in decades.withIndex()) {
            EraChip(
                label = eraLabel(decade),
                isSelected = decade == selectedDecade || decade == startingDecade,
                isStarting = decade == startingDecade,
                enterIndex = index,
                onClick = { onSelect(decade) },
            )
        }
    }
}

/** One pill of the era pickers, with the same press and colours as the other chips but animated. */
@Composable
fun EraChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isStarting: Boolean = false,
    enterIndex: Int = 0,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val enterProgress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(enterDelayMillis(enterIndex))
        enterProgress.animateTo(1f, tween(ENTER_MS, easing = EmphasizedEasing))
    }
    var backgroundTarget = DriftTheme.colors.surfaceRaised
    var textTarget = MaterialTheme.colorScheme.onSurface
    if (isSelected) {
        backgroundTarget = MaterialTheme.colorScheme.onSurface
        textTarget = Canvas
    }
    val background by animateColorAsState(
        targetValue = backgroundTarget,
        animationSpec = tween(COLOR_MS, easing = EmphasizedEasing),
        label = "eraChipBackground",
    )
    val textColor by animateColorAsState(
        targetValue = textTarget,
        animationSpec = tween(COLOR_MS, easing = EmphasizedEasing),
        label = "eraChipText",
    )
    val pulse = pulseAlpha(isStarting)
    val risePixels = with(LocalDensity.current) { ENTER_RISE_DP.dp.toPx() }
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = textColor,
        maxLines = 1,
        modifier = modifier
            .graphicsLayer {
                val progress = enterProgress.value
                alpha = progress * pulse
                translationY = (1f - progress) * risePixels
                val scale = ENTER_START_SCALE + (1f - ENTER_START_SCALE) * progress
                scaleX = scale
                scaleY = scale
            }
            .pressScale(interactionSource, CHIP_PRESSED_SCALE)
            .clip(CircleShape)
            .background(background)
            .clickable(interactionSource = interactionSource, indication = LocalIndication.current, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** How long chip number [index] waits before it rises in; later ones share the longest wait. */
internal fun enterDelayMillis(index: Int): Long = minOf(index * ENTER_STAGGER_MS, MAX_ENTER_DELAY_MS).toLong()

/** 1 while idle; while [isActive] it breathes between full and a lower opacity. */
@Composable
private fun pulseAlpha(isActive: Boolean): Float {
    if (!isActive) {
        return 1f
    }
    val transition = rememberInfiniteTransition(label = "eraChipPulse")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = PULSE_LOW_ALPHA,
        animationSpec = infiniteRepeatable(tween(PULSE_MS, easing = LinearEasing), RepeatMode.Reverse),
        label = "eraChipPulseAlpha",
    )
    return alpha
}
