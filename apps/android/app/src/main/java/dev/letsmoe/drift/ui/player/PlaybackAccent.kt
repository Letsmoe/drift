package dev.letsmoe.drift.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.bestFor
import dev.letsmoe.drift.ui.LocalAppContainer

private const val ACCENT_COVER_PIXELS = 128

/** The accent for the song that plays now; [DriftAppTheme][dev.letsmoe.drift.ui.theme.DriftAppTheme] hands it to every screen. */
@Composable
fun rememberPlaybackAccent(): State<Color> {
    val playerController = LocalAppContainer.current.playerController
    val currentTrack by playerController.currentTrack.collectAsStateWithLifecycle()
    val coverUrl = currentTrack?.thumbnails?.bestFor(ACCENT_COVER_PIXELS)?.url
    return rememberCoverAccent(coverUrl)
}
