package dev.letsmoe.drift.ui.screens.importing

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import kotlinx.coroutines.delay

private const val STAGGER_MS = 60L
private const val RISE_MS = 420
private const val RISE_DISTANCE_PX = 56f
private const val STAGGERED_ITEMS = 8

/** How long item [index] waits before it rises; only the first few are staggered so long lists do not crawl in. */
fun riseDelayMillis(index: Int): Long = index.coerceAtMost(STAGGERED_ITEMS) * STAGGER_MS

/**
 * Fades an item in while it rises a little, one after another. It plays once per item, not again when
 * a lazy list brings the item back into view.
 */
fun Modifier.riseIn(index: Int): Modifier = composed {
    var hasPlayed by rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (hasPlayed) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (hasPlayed) {
            return@LaunchedEffect
        }
        delay(riseDelayMillis(index))
        progress.animateTo(1f, tween(RISE_MS, easing = EmphasizedEasing))
        hasPlayed = true
    }
    graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * RISE_DISTANCE_PX
    }
}
