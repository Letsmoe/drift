package dev.letsmoe.drift.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.player.NowPlayingTool
import dev.letsmoe.drift.player.availableTools
import dev.letsmoe.drift.player.rabbitHoleArtistId
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.openEqualizer
import dev.letsmoe.drift.ui.navigation.openRabbitHole
import dev.letsmoe.drift.ui.theme.DriftTheme

private val FlankButtonSize = 40.dp

/**
 * Autoplay on the left and the queue on the right, with the labelled tools between them: lyrics,
 * sleep timer, equaliser and, when the song has an artist to start from, the rabbit hole.
 * Tools that open a page close the player first, like the artist link above them.
 */
@Composable
internal fun NowPlayingBottomRow(
    track: Track,
    isLyricsOpen: Boolean,
    onToggleLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    onClosePlayer: () -> Unit,
) {
    val player = LocalAppContainer.current.playerController
    val queue by player.queue.collectAsStateWithLifecycle()
    var autoplayTint = DriftTheme.colors.textMuted
    if (queue.autoplay) {
        autoplayTint = MaterialTheme.colorScheme.primary
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { player.setAutoplay(!queue.autoplay) }, modifier = Modifier.size(FlankButtonSize)) {
            Icon(DriftIcons.Infinity.outline, contentDescription = "Autoplay", tint = autoplayTint)
        }
        for (tool in availableTools(track)) {
            ToolFor(
                tool = tool,
                track = track,
                isLyricsOpen = isLyricsOpen,
                onToggleLyrics = onToggleLyrics,
                onClosePlayer = onClosePlayer,
                modifier = Modifier.weight(1f),
            )
        }
        IconButton(onClick = onOpenQueue, modifier = Modifier.size(FlankButtonSize)) {
            Icon(DriftIcons.Queue.outline, contentDescription = "Queue")
        }
    }
}

@Composable
private fun ToolFor(
    tool: NowPlayingTool,
    track: Track,
    isLyricsOpen: Boolean,
    onToggleLyrics: () -> Unit,
    onClosePlayer: () -> Unit,
    modifier: Modifier,
) {
    when (tool) {
        NowPlayingTool.Lyrics -> LyricsTool(isLyricsOpen, onToggleLyrics, modifier)
        NowPlayingTool.Sleep -> SleepTimerTool(modifier)
        NowPlayingTool.Equalizer -> EqualizerTool(onClosePlayer, modifier)
        NowPlayingTool.RabbitHole -> RabbitHoleTool(track, onClosePlayer, modifier)
    }
}

@Composable
private fun LyricsTool(isOpen: Boolean, onToggle: () -> Unit, modifier: Modifier) {
    NowPlayingToolButton(
        icon = DriftIcons.Lyrics,
        isActive = isOpen,
        contentDescription = "Lyrics",
        onClick = onToggle,
        modifier = modifier,
    ) { color ->
        NowPlayingToolLabel(text = NowPlayingTool.Lyrics.label, color = color)
    }
}

@Composable
private fun EqualizerTool(onClosePlayer: () -> Unit, modifier: Modifier) {
    val navController = LocalNavController.current
    val equalizer by LocalAppContainer.current.settings.equalizer.collectAsStateWithLifecycle()
    NowPlayingToolButton(
        icon = DriftIcons.Equalizer,
        isActive = equalizer.isEnabled,
        contentDescription = "Equaliser",
        onClick = {
            onClosePlayer()
            navController.openEqualizer()
        },
        modifier = modifier,
    ) { color ->
        NowPlayingToolLabel(text = NowPlayingTool.Equalizer.label, color = color)
    }
}

@Composable
private fun RabbitHoleTool(track: Track, onClosePlayer: () -> Unit, modifier: Modifier) {
    val navController = LocalNavController.current
    val artistId = rabbitHoleArtistId(track)
    if (artistId == null) {
        return
    }
    NowPlayingToolButton(
        icon = DriftIcons.Rabbit,
        isActive = false,
        contentDescription = "Rabbit hole",
        onClick = {
            onClosePlayer()
            navController.openRabbitHole(artistId)
        },
        modifier = modifier,
    ) { color ->
        NowPlayingToolLabel(text = NowPlayingTool.RabbitHole.label, color = color)
    }
}
