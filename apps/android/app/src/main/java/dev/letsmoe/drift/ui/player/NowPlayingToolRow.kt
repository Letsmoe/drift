package dev.letsmoe.drift.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.player.NowPlayingTool
import dev.letsmoe.drift.player.autoplayTooltip
import dev.letsmoe.drift.player.availableTools
import dev.letsmoe.drift.player.rabbitHoleArtistId
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.openEqualizer
import dev.letsmoe.drift.ui.navigation.openRabbitHole

/**
 * Autoplay on the left and the queue on the right, with the icon-only tools between them: lyrics,
 * sleep timer, equaliser and, when the song has an artist to start from, the rabbit hole. A long
 * press on any of them says what it does. Tools that open a page close the player first, like the
 * artist link above them.
 */
@Composable
internal fun NowPlayingBottomRow(
    track: Track,
    isLyricsOpen: Boolean,
    onToggleLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    onClosePlayer: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AutoplayTool()
        for (tool in availableTools(track)) {
            ToolFor(
                tool = tool,
                track = track,
                isLyricsOpen = isLyricsOpen,
                onToggleLyrics = onToggleLyrics,
                onClosePlayer = onClosePlayer,
            )
        }
        QueueTool(onOpenQueue)
    }
}

@Composable
private fun AutoplayTool() {
    val player = LocalAppContainer.current.playerController
    val queue by player.queue.collectAsStateWithLifecycle()
    NowPlayingToolButton(
        icon = DriftIcons.Infinity,
        isActive = queue.autoplay,
        contentDescription = "Autoplay",
        tooltip = autoplayTooltip(queue.autoplay),
        onClick = { player.setAutoplay(!queue.autoplay) },
    )
}

@Composable
private fun QueueTool(onOpenQueue: () -> Unit) {
    NowPlayingToolButton(
        icon = DriftIcons.Queue,
        isActive = false,
        contentDescription = "Queue",
        tooltip = "Queue",
        onClick = onOpenQueue,
    )
}

@Composable
private fun ToolFor(
    tool: NowPlayingTool,
    track: Track,
    isLyricsOpen: Boolean,
    onToggleLyrics: () -> Unit,
    onClosePlayer: () -> Unit,
) {
    when (tool) {
        NowPlayingTool.Lyrics -> LyricsTool(isLyricsOpen, onToggleLyrics)
        NowPlayingTool.Sleep -> SleepTimerTool()
        NowPlayingTool.Equalizer -> EqualizerTool(onClosePlayer)
        NowPlayingTool.RabbitHole -> RabbitHoleTool(track, onClosePlayer)
    }
}

@Composable
private fun LyricsTool(isOpen: Boolean, onToggle: () -> Unit) {
    NowPlayingToolButton(
        icon = DriftIcons.Lyrics,
        isActive = isOpen,
        contentDescription = NowPlayingTool.Lyrics.label,
        tooltip = NowPlayingTool.Lyrics.label,
        onClick = onToggle,
    )
}

@Composable
private fun EqualizerTool(onClosePlayer: () -> Unit) {
    val navController = LocalNavController.current
    val equalizer by LocalAppContainer.current.settings.equalizer.collectAsStateWithLifecycle()
    NowPlayingToolButton(
        icon = DriftIcons.Equalizer,
        isActive = equalizer.isEnabled,
        contentDescription = NowPlayingTool.Equalizer.label,
        tooltip = NowPlayingTool.Equalizer.label,
        onClick = {
            onClosePlayer()
            navController.openEqualizer()
        },
    )
}

@Composable
private fun RabbitHoleTool(track: Track, onClosePlayer: () -> Unit) {
    val navController = LocalNavController.current
    val artistId = rabbitHoleArtistId(track)
    if (artistId == null) {
        return
    }
    NowPlayingToolButton(
        icon = DriftIcons.Rabbit,
        isActive = false,
        contentDescription = NowPlayingTool.RabbitHole.label,
        tooltip = NowPlayingTool.RabbitHole.label,
        onClick = {
            onClosePlayer()
            navController.openRabbitHole(artistId)
        },
    )
}
