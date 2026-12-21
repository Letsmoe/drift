package dev.letsmoe.drift.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.QueueEntry
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.components.Cover
import dev.letsmoe.drift.ui.components.dimmed
import dev.letsmoe.drift.ui.player.lyrics.LyricsPanel
import dev.letsmoe.drift.ui.theme.DriftTheme

private val CardShape = RoundedCornerShape(20.dp)
private val LyricsCardHeight = 380.dp
private const val UP_NEXT_COUNT = 5
// How far the cards' fill moves from the cover colour toward black.
private const val CARD_DARKENING = 0.35f

/**
 * The cards under the player in the side panel: the lyrics of the playing song, then the next
 * songs in the queue. On a phone neither is needed, as lyrics and queue each open over the player.
 */
@Composable
fun ColumnScope.PlayerPanelCards(track: Track, coverColor: Color, onOpenQueue: () -> Unit) {
    val cardColor = lerp(coverColor, Color.Black, CARD_DARKENING)
    LyricsCard(track = track, cardColor = cardColor)
    UpNextCard(cardColor = cardColor, onOpenQueue = onOpenQueue)
}

@Composable
private fun LyricsCard(track: Track, cardColor: Color) {
    PanelCard(cardColor = cardColor) {
        CardTitle(text = "Lyrics")
        LyricsPanel(
            track = track,
            tint = { cardColor },
            followsOnly = true,
            modifier = Modifier
                .fillMaxWidth()
                .height(LyricsCardHeight)
                .padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun UpNextCard(cardColor: Color, onOpenQueue: () -> Unit) {
    val player = LocalAppContainer.current.playerController
    val queueView by player.queueView.collectAsStateWithLifecycle()
    val upcoming = queueView.state.upcomingEntries.take(UP_NEXT_COUNT)
    PanelCard(cardColor = cardColor) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CardTitle(text = "Up next", modifier = Modifier.weight(1f))
            TextButton(onClick = onOpenQueue) { Text("Open queue") }
        }
        if (upcoming.isEmpty()) {
            Text(
                text = "Nothing queued after this song.",
                style = MaterialTheme.typography.bodyMedium,
                color = DriftTheme.colors.textMuted,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
        for (entry in upcoming) {
            UpNextRow(entry = entry, canJump = !queueView.isHostQueue, onJump = { player.jump(entry.id) })
        }
    }
}

@Composable
private fun UpNextRow(entry: QueueEntry, canJump: Boolean, onJump: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .dimmed(entry.isSkipped)
            .clickable(enabled = canJump, onClick = onJump)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Cover(entry.track.thumbnails, size = 40.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(entry.track.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = entry.track.artistNames,
                style = MaterialTheme.typography.bodySmall,
                color = DriftTheme.colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PanelCard(cardColor: Color, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .padding(top = 12.dp)
            .fillMaxWidth()
            .clip(CardShape)
            .background(cardColor)
            .padding(vertical = 8.dp),
        content = content,
    )
}

@Composable
private fun CardTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}
