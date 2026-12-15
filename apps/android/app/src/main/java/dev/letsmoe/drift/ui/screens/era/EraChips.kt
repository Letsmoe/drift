package dev.letsmoe.drift.ui.screens.era

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.era.eraLabel
import dev.letsmoe.drift.era.eraPalette
import dev.letsmoe.drift.era.readableInk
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
private const val IDLE_PILL_ALPHA = 0.72f
private const val SELECTED_PILL_SCALE = 1.06f
private const val PILL_RING_ALPHA = 0.95f

/**
 * Pills for choosing a decade, each in its decade's colours: they rise in one after another, the
 * chosen one gets a light ring and the one being started pulses until the radio plays.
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
            DecadePill(
                decade = decade,
                isSelected = decade == selectedDecade || decade == startingDecade,
                isStarting = decade == startingDecade,
                enterIndex = index,
                onClick = { onSelect(decade) },
            )
        }
    }
}

/** A small pill in the gradient of [decade]'s card. */
@Composable
private fun DecadePill(
    decade: Int,
    isSelected: Boolean,
    isStarting: Boolean,
    enterIndex: Int,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val palette = eraPalette(decade)
    var emphasisTarget = 0f
    if (isSelected) {
        emphasisTarget = 1f
    }
    val emphasis by animateFloatAsState(
        targetValue = emphasisTarget,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "decadePillEmphasis",
    )
    val brush = Brush.horizontalGradient(listOf(eraColor(palette.top), eraColor(palette.bottom)))
    Text(
        text = eraLabel(decade),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = eraColor(readableInk(palette.bottom)),
        maxLines = 1,
        modifier = Modifier
            .eraRiseIn(enterIndex)
            .graphicsLayer {
                val scale = 1f + (SELECTED_PILL_SCALE - 1f) * emphasis
                scaleX = scale
                scaleY = scale
                alpha = (IDLE_PILL_ALPHA + (1f - IDLE_PILL_ALPHA) * emphasis)
            }
            .pulsing(isStarting)
            .pressScale(interactionSource, CHIP_PRESSED_SCALE)
            .clip(CircleShape)
            .background(brush)
            .border(2.dp, Color.White.copy(alpha = PILL_RING_ALPHA * emphasis), CircleShape)
            .clickable(interactionSource = interactionSource, indication = LocalIndication.current, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** One plain pill of the era pickers, for actions such as "Try again". */
@Composable
fun EraChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enterIndex: Int = 0,
) {
    val interactionSource = remember { MutableInteractionSource() }
    var backgroundTarget = DriftTheme.colors.surfaceRaised
    var textTarget = MaterialTheme.colorScheme.onSurface
    if (isSelected) {
        backgroundTarget = MaterialTheme.colorScheme.onSurface
        textTarget = Canvas
    }
    val background by animateColorAsState(backgroundTarget, tween(COLOR_MS, easing = EmphasizedEasing), label = "eraChipBackground")
    val textColor by animateColorAsState(textTarget, tween(COLOR_MS, easing = EmphasizedEasing), label = "eraChipText")
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = textColor,
        maxLines = 1,
        modifier = modifier
            .eraRiseIn(enterIndex)
            .pressScale(interactionSource, CHIP_PRESSED_SCALE)
            .clip(CircleShape)
            .background(background)
            .clickable(interactionSource = interactionSource, indication = LocalIndication.current, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** The element fades in, rises and grows into place after [index] earlier ones, once, when it first shows. */
fun Modifier.eraRiseIn(index: Int): Modifier = composed {
    val enterProgress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(enterDelayMillis(index))
        enterProgress.animateTo(1f, tween(ENTER_MS, easing = EmphasizedEasing))
    }
    val risePixels = with(LocalDensity.current) { ENTER_RISE_DP.dp.toPx() }
    graphicsLayer {
        val progress = enterProgress.value
        alpha = progress
        translationY = (1f - progress) * risePixels
        val scale = ENTER_START_SCALE + (1f - ENTER_START_SCALE) * progress
        scaleX = scale
        scaleY = scale
    }
}

/** How long element number [index] waits before it rises in; later ones share the longest wait. */
internal fun enterDelayMillis(index: Int): Long = minOf(index * ENTER_STAGGER_MS, MAX_ENTER_DELAY_MS).toLong()

/** While [isActive] the element breathes between full and a lower opacity. */
@Composable
internal fun Modifier.pulsing(isActive: Boolean): Modifier {
    if (!isActive) {
        return this
    }
    val transition = rememberInfiniteTransition(label = "eraPulse")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = PULSE_LOW_ALPHA,
        animationSpec = infiniteRepeatable(tween(PULSE_MS, easing = LinearEasing), RepeatMode.Reverse),
        label = "eraPulseAlpha",
    )
    return graphicsLayer { this.alpha = alpha }
}
