package dev.letsmoe.drift.ui.screens.vibe

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.Vibe
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.theme.Canvas
import dev.letsmoe.drift.vibe.vibeColors

private val TopBarHeight = 56.dp
private val HeaderMinimumHeight = 300.dp
private const val COLOR_MS = 900
private const val SPREAD_MS = 1100
private const val LINE_MS = 520
private const val LINE_STAGGER_MS = 90
private const val LINE_RISE_DP = 14
private const val GRADIENT_START_STOP = 0.25f
private const val GRADIENT_SPREAD_STOP = 0.35f
private const val SETTLED_ALPHA = 0.6f
private const val EYEBROW_ALPHA = 0.8f
private const val SUBTITLE_ALPHA = 0.85f

/** What the header says under the name, whatever the phrase. */
internal const val VIBE_SOURCE_LINE = "From your taste and YouTube Music"

/**
 * The big header of a vibe mix: a gradient in the vibe's colours that grows from the page's
 * background once the core has read the phrase (rain is blue-grey, sun is warm), then the name and
 * a line about where the songs come from, rising in one after another. [songCount] is shown once
 * the mix is built.
 */
@Composable
fun VibeHeader(title: String, vibe: Vibe?, songCount: Int?, modifier: Modifier = Modifier) {
    val colors = remember(vibe) { vibe?.let { reading -> vibeColors(reading.themes, reading.phrase) } }
    var topTarget = Canvas
    var bottomTarget = Canvas
    var spreadTarget = 0f
    if (colors != null) {
        topTarget = Color(colors.top)
        bottomTarget = Color(colors.bottom)
        spreadTarget = 1f
    }
    val top by animateColorAsState(topTarget, tween(COLOR_MS, easing = EmphasizedEasing), label = "vibeTop")
    val bottom by animateColorAsState(bottomTarget, tween(COLOR_MS, easing = EmphasizedEasing), label = "vibeBottom")
    val spread by animateFloatAsState(spreadTarget, tween(SPREAD_MS, easing = EmphasizedEasing), label = "vibeSpread")
    val brush = Brush.verticalGradient(
        0f to top,
        (GRADIENT_START_STOP + GRADIENT_SPREAD_STOP * spread) to bottom.copy(alpha = SETTLED_ALPHA),
        1f to Color.Transparent,
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(brush)
            .statusBarsPadding()
            .heightIn(min = HeaderMinimumHeight)
            .padding(start = 24.dp, end = 24.dp, top = TopBarHeight, bottom = 24.dp),
        verticalArrangement = Arrangement.Bottom,
    ) {
        RisingLine(index = 0) {
            Text(
                text = "VIBE MIX",
                style = MaterialTheme.typography.labelLarge,
                color = Color.White.copy(alpha = EYEBROW_ALPHA),
            )
        }
        RisingLine(index = 1) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        RisingLine(index = 2) {
            Text(
                text = subtitleOf(songCount),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = SUBTITLE_ALPHA),
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/** "From your taste and YouTube Music", with the song count once there is one. */
internal fun subtitleOf(songCount: Int?): String {
    if (songCount == null || songCount <= 0) {
        return VIBE_SOURCE_LINE
    }
    return "$VIBE_SOURCE_LINE · $songCount songs"
}

/** A line that fades in and rises into place after the lines above it. */
@Composable
private fun RisingLine(index: Int, content: @Composable () -> Unit) {
    val progress = remember { Animatable(0f) }
    val risePixels = with(LocalDensity.current) { LINE_RISE_DP.dp.toPx() }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(LINE_MS, delayMillis = index * LINE_STAGGER_MS, easing = EmphasizedEasing))
    }
    Column(
        modifier = Modifier.graphicsLayer {
            alpha = progress.value
            translationY = (1f - progress.value) * risePixels
        },
    ) {
        content()
    }
}
