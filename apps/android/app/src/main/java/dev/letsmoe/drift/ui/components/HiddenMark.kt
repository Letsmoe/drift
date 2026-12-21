package dev.letsmoe.drift.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.theme.DriftTheme

private const val DIMMED_ALPHA = 0.45f
private const val DIM_MS = 260

/**
 * Fades the content to [DIMMED_ALPHA] while [isDimmed], for songs the queue steps over (hidden or
 * unavailable); the alpha is read in the graphics layer, so it never recomposes.
 */
fun Modifier.dimmed(isDimmed: Boolean): Modifier = composed {
    val alpha by animateFloatAsState(
        targetValue = if (isDimmed) DIMMED_ALPHA else 1f,
        animationSpec = tween(DIM_MS, easing = EmphasizedEasing),
        label = "dimmed",
    )
    graphicsLayer { this.alpha = alpha }
}

/** The small eye-off icon next to a hidden song. */
@Composable
fun HiddenMark(modifier: Modifier = Modifier) {
    Icon(
        imageVector = DriftIcons.Hidden.outline,
        contentDescription = "Hidden",
        tint = DriftTheme.colors.textMuted,
        modifier = modifier.size(16.dp),
    )
}

/** The small prohibit icon next to a song YouTube will not play in this country. */
@Composable
fun UnavailableMark(modifier: Modifier = Modifier) {
    Icon(
        imageVector = DriftIcons.Unavailable.outline,
        contentDescription = "Not available in your country",
        tint = DriftTheme.colors.textMuted,
        modifier = modifier.size(16.dp),
    )
}
