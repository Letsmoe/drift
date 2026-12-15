package dev.letsmoe.drift.ui.screens.downloads

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.theme.DriftTheme

private const val FLOAT_DISTANCE_PX = 10f
private const val FLOAT_MS = 2400

/** Shown when nothing is downloaded: what downloads are for and the two ways to get some. */
@Composable
fun DownloadsEmptyState(smartIsOn: Boolean, onOpenSettings: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FloatingDownloadIcon()
        Text(
            text = "Nothing downloaded yet",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(top = 12.dp),
        )
        Text(
            text = "Downloaded music plays without a connection and shows up here.",
            style = MaterialTheme.typography.bodyMedium,
            color = DriftTheme.colors.textMuted,
            textAlign = TextAlign.Center,
        )
        Column(modifier = Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HintCard(
                icon = DriftIcons.Sparkle.filled,
                title = smartHintTitle(smartIsOn),
                body = "Your most played songs and new likes are kept offline on their own, within a storage limit.",
            )
            HintCard(
                icon = DriftIcons.Download.outline,
                title = "Albums and playlists",
                body = "Tap the download button on an album or playlist to keep all of it on this device.",
            )
        }
        if (!smartIsOn) {
            FilledTonalButton(onClick = onOpenSettings, modifier = Modifier.padding(top = 8.dp)) {
                Text("Turn on smart downloads")
            }
        }
    }
}

private fun smartHintTitle(smartIsOn: Boolean): String {
    if (smartIsOn) {
        return "Smart downloads are on"
    }
    return "Smart downloads"
}

@Composable
private fun FloatingDownloadIcon() {
    val transition = rememberInfiniteTransition(label = "emptyFloat")
    val offset by transition.animateFloat(
        initialValue = 0f,
        targetValue = -FLOAT_DISTANCE_PX,
        animationSpec = infiniteRepeatable(tween(FLOAT_MS, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "emptyFloatOffset",
    )
    val primary = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .size(96.dp)
            .graphicsLayer { translationY = offset }
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(primary.copy(alpha = 0.3f), primary.copy(alpha = 0.06f)))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = DriftIcons.Download.filled,
            contentDescription = null,
            tint = primary,
            modifier = Modifier.size(40.dp),
        )
    }
}

@Composable
private fun HintCard(icon: ImageVector, title: String, body: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(text = body, style = MaterialTheme.typography.bodySmall, color = DriftTheme.colors.textMuted)
        }
    }
}
