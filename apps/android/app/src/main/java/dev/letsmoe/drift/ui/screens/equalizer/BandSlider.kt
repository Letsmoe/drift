package dev.letsmoe.drift.ui.screens.equalizer

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.sound.BAND_GAIN_STEP_DECIBELS
import dev.letsmoe.drift.sound.EQUALIZER_GAIN_LIMIT_DECIBELS
import dev.letsmoe.drift.sound.bandGainForFraction
import dev.letsmoe.drift.sound.fractionForBandGain
import dev.letsmoe.drift.sound.formatBandGain
import dev.letsmoe.drift.ui.theme.DriftTheme

private val SLIDER_MIN_HEIGHT = 96.dp
private val THUMB_RADIUS = 11.dp
private val TRACK_WIDTH = 4.dp
private const val SETTLE_STIFFNESS = Spring.StiffnessMediumLow
private const val SETTLE_DAMPING = 0.72f

/**
 * One band of the equaliser as a vertical slider: its gain above, the track in the middle and the
 * band's frequency below. Dragging follows the finger exactly; a preset change glides the thumb
 * to its new place.
 */
@Composable
fun BandSlider(
    frequencyLabel: String,
    gainDecibels: Float,
    isEnabled: Boolean,
    onGainChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isDragging by remember { mutableStateOf(false) }
    val shownGain by animateFloatAsState(
        targetValue = gainDecibels,
        animationSpec = glideSpec(isDragging),
        label = "bandGain",
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = formatBandGain(roundedForLabel(shownGain)),
            style = MaterialTheme.typography.labelMedium,
            color = labelColor(isEnabled),
        )
        BandTrack(
            modifier = Modifier.weight(1f),
            gainDecibels = shownGain,
            isEnabled = isEnabled,
            description = "$frequencyLabel band",
            currentGain = gainDecibels,
            onDragStateChange = { dragging -> isDragging = dragging },
            onGainChange = onGainChange,
        )
        Text(
            text = frequencyLabel,
            style = MaterialTheme.typography.labelSmall,
            color = DriftTheme.colors.textMuted,
        )
    }
}

private fun glideSpec(isDragging: Boolean): androidx.compose.animation.core.AnimationSpec<Float> {
    if (isDragging) {
        return snap()
    }
    return SpringSpec(dampingRatio = SETTLE_DAMPING, stiffness = SETTLE_STIFFNESS)
}

// The label counts in the same half decibel steps the slider moves in while the thumb glides.
private fun roundedForLabel(gainDecibels: Float): Float {
    return Math.round(gainDecibels / BAND_GAIN_STEP_DECIBELS) * BAND_GAIN_STEP_DECIBELS
}

@Composable
private fun labelColor(isEnabled: Boolean): Color {
    if (isEnabled) {
        return MaterialTheme.colorScheme.onSurface
    }
    return DriftTheme.colors.textDim
}

@Composable
private fun BandTrack(
    modifier: Modifier,
    gainDecibels: Float,
    isEnabled: Boolean,
    description: String,
    currentGain: Float,
    onDragStateChange: (Boolean) -> Unit,
    onGainChange: (Float) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val activeColor = trackActiveColor(isEnabled)
    val trackColor = DriftTheme.colors.border
    val latestGain = rememberLatestValue(currentGain)
    // The gesture below outlives recompositions, so it must call the newest lambda.
    val latestOnGainChange by rememberUpdatedState(onGainChange)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = SLIDER_MIN_HEIGHT)
            .semantics {
                contentDescription = description
                stateDescription = formatBandGain(currentGain)
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = currentGain,
                    range = -EQUALIZER_GAIN_LIMIT_DECIBELS..EQUALIZER_GAIN_LIMIT_DECIBELS,
                )
                setProgress { target ->
                    onGainChange(target.coerceIn(-EQUALIZER_GAIN_LIMIT_DECIBELS, EQUALIZER_GAIN_LIMIT_DECIBELS))
                    true
                }
            }
            .pointerInput(Unit) {
                val thumbRadiusPx = THUMB_RADIUS.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    onDragStateChange(true)
                    var previous = latestGain.value
                    val update = { positionY: Float ->
                        val next = bandGainForFraction(fractionAt(positionY, size.height.toFloat(), thumbRadiusPx))
                        if (next != previous) {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                            previous = next
                            latestOnGainChange(next)
                        }
                    }
                    update(down.position.y)
                    drag(down.id) { change ->
                        update(change.position.y)
                        change.consume()
                    }
                    onDragStateChange(false)
                }
            },
    ) {
        drawBandTrack(gainDecibels, trackColor, activeColor, isEnabled)
    }
}

@Composable
private fun trackActiveColor(isEnabled: Boolean): Color {
    if (isEnabled) {
        return DriftTheme.colors.accent
    }
    return DriftTheme.colors.textDim
}

@Composable
private fun rememberLatestValue(value: Float): LatestValue {
    val holder = remember { LatestValue(value) }
    holder.value = value
    return holder
}

private class LatestValue(var value: Float)

// 0 at the bottom of the usable track, 1 at the top.
private fun fractionAt(positionY: Float, height: Float, thumbRadiusPx: Float): Float {
    val usable = height - 2f * thumbRadiusPx
    return 1f - (positionY - thumbRadiusPx) / usable
}

private fun DrawScope.drawBandTrack(gainDecibels: Float, trackColor: Color, activeColor: Color, isEnabled: Boolean) {
    val thumbRadiusPx = THUMB_RADIUS.toPx()
    val trackWidthPx = TRACK_WIDTH.toPx()
    val centerX = size.width / 2f
    val topY = thumbRadiusPx
    val bottomY = size.height - thumbRadiusPx
    val middleY = (topY + bottomY) / 2f
    val thumbY = bottomY - fractionForBandGain(gainDecibels) * (bottomY - topY)

    drawLine(trackColor, Offset(centerX, topY), Offset(centerX, bottomY), trackWidthPx, StrokeCap.Round)
    drawLine(trackColor, Offset(centerX - 9.dp.toPx(), middleY), Offset(centerX + 9.dp.toPx(), middleY), 1.5.dp.toPx())
    drawLine(activeColor, Offset(centerX, middleY), Offset(centerX, thumbY), trackWidthPx, StrokeCap.Round)
    drawThumb(Offset(centerX, thumbY), thumbRadiusPx, activeColor, isEnabled)
}

private fun DrawScope.drawThumb(center: Offset, radiusPx: Float, color: Color, isEnabled: Boolean) {
    if (isEnabled) {
        drawCircle(color.copy(alpha = 0.22f), radiusPx * 1.7f, center)
    }
    drawCircle(color, radiusPx, center)
    drawCircle(Color.Black.copy(alpha = 0.18f), radiusPx * 0.38f, center)
}
