package dev.letsmoe.drift.ui.screens.discover

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.ui.icons.DriftIcons
import kotlinx.coroutines.delay

private const val BURST_START_SCALE = 0.4f
private const val BURST_PEAK_SCALE = 1.15f
private const val HOLD_MS = 360L
private const val FADE_MS = 240
private val HeartSize = 96.dp

/**
 * A big heart that pops up in the middle of the page each time [pops] goes up, for a like by
 * double tap. It grows with a bounce, holds for a moment and fades.
 */
@Composable
fun HeartBurst(pops: Int, modifier: Modifier = Modifier) {
    val scale = remember { Animatable(0f) }
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(pops) {
        if (pops == 0) {
            return@LaunchedEffect
        }
        scale.snapTo(BURST_START_SCALE)
        alpha.snapTo(1f)
        scale.animateTo(BURST_PEAK_SCALE, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
        delay(HOLD_MS)
        alpha.animateTo(0f, tween(FADE_MS))
    }
    Icon(
        imageVector = DriftIcons.Heart.filled,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = modifier
            .size(HeartSize)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                this.alpha = alpha.value
            },
    )
}
