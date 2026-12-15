package dev.letsmoe.drift.ui.screens.search

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.search.lyricHintDescription
import dev.letsmoe.drift.search.lyricHintExampleAt
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.components.rememberAppearProgress
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.theme.DriftTheme
import kotlinx.coroutines.delay

private const val EXAMPLE_HOLD_MS = 2_800L
private const val ENTER_RISE_DP = 12
private const val ACCENT_BACKGROUND_ALPHA = 0.16f
private val FloatSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
private val OffsetSpring = spring<IntOffset>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)

/** A card for the empty search page that says lyrics can be searched; tapping it puts the cursor in the field. */
fun LazyListScope.lyricsHint(onClick: () -> Unit) {
    item(key = "lyrics-hint") {
        LyricsHintCard(onClick = onClick, modifier = Modifier.animateItem())
    }
}

@Composable
private fun LyricsHintCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val enterProgress = rememberAppearProgress(index = 2)
    val risePixels = with(LocalDensity.current) { ENTER_RISE_DP.dp.toPx() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .graphicsLayer {
                alpha = enterProgress.value
                translationY = (1f - enterProgress.value) * risePixels
            }
            .pressScaleClickable(onClick = onClick)
            .clip(RoundedCornerShape(16.dp))
            .background(DriftTheme.colors.surfaceRaised)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = ACCENT_BACKGROUND_ALPHA)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = DriftIcons.Lyrics.filled,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text("Search by lyrics", style = MaterialTheme.typography.titleSmall, maxLines = 1)
            Text(
                text = lyricHintDescription(),
                style = MaterialTheme.typography.bodySmall,
                color = DriftTheme.colors.textMuted,
            )
            CyclingExample()
        }
    }
}

/** Shows one remembered line at a time, each sliding up as the next one takes over. */
@Composable
private fun CyclingExample() {
    var exampleIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(EXAMPLE_HOLD_MS)
            exampleIndex += 1
        }
    }
    AnimatedContent(
        targetState = exampleIndex,
        transitionSpec = {
            (slideInVertically(OffsetSpring) { height -> height / 2 } + fadeIn(FloatSpring)) togetherWith
                (slideOutVertically(OffsetSpring) { height -> -height / 2 } + fadeOut(FloatSpring))
        },
        label = "lyricHintExample",
        modifier = Modifier.padding(top = 6.dp),
    ) { index ->
        Text(
            text = "\"${lyricHintExampleAt(index)}\"",
            style = MaterialTheme.typography.bodyMedium,
            fontStyle = FontStyle.Italic,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
