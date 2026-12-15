package dev.letsmoe.drift.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.theme.DriftTheme

private const val FILL_DURATION_MS = 600
private const val COLOR_DURATION_MS = 300

// Above this much of the limit the bar turns to the error colour, so a nearly full set stands out.
private const val NEARLY_FULL_FRACTION = 0.9f

/** How much of a limit is used. The fill glides to a new [fraction] and is drawn without recomposing. */
@Composable
fun StorageBar(fraction: Float, modifier: Modifier = Modifier, barHeight: Dp = 8.dp) {
    val animatedFraction by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = tween(FILL_DURATION_MS, easing = EmphasizedEasing),
        label = "storageFraction",
    )
    val fillColor by animateColorAsState(
        targetValue = fillColorFor(fraction),
        animationSpec = tween(COLOR_DURATION_MS),
        label = "storageColor",
    )
    val trackColor = DriftTheme.colors.surfaceRaised
    val shape = RoundedCornerShape(barHeight / 2)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight)
            .clip(shape)
            .drawBehind {
                drawRect(trackColor)
                drawRoundRect(
                    color = fillColor,
                    size = Size(size.width * animatedFraction, size.height),
                    cornerRadius = CornerRadius(size.height / 2),
                )
            },
    )
}

@Composable
private fun fillColorFor(fraction: Float): Color {
    if (fraction >= NEARLY_FULL_FRACTION) {
        return MaterialTheme.colorScheme.error
    }
    return MaterialTheme.colorScheme.primary
}
