package dev.letsmoe.drift.ui.screens.importing

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.ui.theme.DriftTheme
import kotlin.math.PI
import kotlin.math.sin

private const val FLOAT_MS = 3600
private const val FLOAT_DISTANCE_DP = 5f
private const val PHASE_PER_TILE = 1.15f
private const val WASH_ALPHA = 0.32f

/** The Source step's opening: the services floating over a wash of their colours, and what this page does in one line. */
@Composable
internal fun ImportHero(modifier: Modifier = Modifier) {
    val washColors = ImportProvider.entries.map { provider -> brandOf(provider).deep.copy(alpha = WASH_ALPHA) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(washColors))
            .background(Brush.verticalGradient(listOf(DriftTheme.colors.surfaceRaised.copy(alpha = 0.2f), DriftTheme.colors.surfaceRaised)))
            .padding(horizontal = 20.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        FloatingTiles()
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Start where your music lives", style = MaterialTheme.typography.titleLarge)
            Text(
                "Bring your playlists, likes and listening history over from another service.",
                style = MaterialTheme.typography.bodyMedium,
                color = DriftTheme.colors.textMuted,
            )
        }
    }
}

@Composable
private fun FloatingTiles() {
    val transition = rememberInfiniteTransition(label = "heroFloat")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(FLOAT_MS, easing = LinearEasing)),
        label = "phase",
    )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        ImportProvider.entries.forEachIndexed { index, provider ->
            ProviderTile(
                provider = provider,
                size = 48.dp,
                modifier = Modifier.graphicsLayer {
                    translationY = sin(phase + index * PHASE_PER_TILE) * FLOAT_DISTANCE_DP * density
                },
            )
        }
    }
}
