package dev.letsmoe.drift.ui.player.lyrics

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing

private const val STAGE_SWAP_MS = 380
private const val COVER_FADE_MS = 260
private const val HIDDEN_COVER_SCALE = 0.92f
private const val PANEL_SLIDE_DIVISOR = 12

/**
 * The middle of Now Playing: the cover, or the lyrics of [track] fading in over it. The cover stays
 * composed while hidden so its shared transition with the mini player keeps working.
 */
@Composable
fun NowPlayingStage(
    track: Track,
    isLyricsOpen: Boolean,
    tint: () -> Color,
    modifier: Modifier = Modifier,
    cover: @Composable () -> Unit,
) {
    val coverVisibility by animateFloatAsState(
        targetValue = if (isLyricsOpen) 0f else 1f,
        animationSpec = tween(COVER_FADE_MS),
        label = "stageCover",
    )
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier.graphicsLayer {
                val scale = HIDDEN_COVER_SCALE + (1f - HIDDEN_COVER_SCALE) * coverVisibility
                alpha = coverVisibility
                scaleX = scale
                scaleY = scale
            },
        ) {
            cover()
        }
        AnimatedVisibility(
            visible = isLyricsOpen,
            enter = fadeIn(tween(STAGE_SWAP_MS, easing = EmphasizedEasing)) +
                slideInVertically(tween(STAGE_SWAP_MS, easing = EmphasizedEasing)) { fullHeight -> fullHeight / PANEL_SLIDE_DIVISOR },
            exit = fadeOut(tween(COVER_FADE_MS)) +
                slideOutVertically(tween(COVER_FADE_MS)) { fullHeight -> fullHeight / PANEL_SLIDE_DIVISOR },
        ) {
            LyricsPanel(track = track, tint = tint, modifier = Modifier.fillMaxSize())
        }
    }
}
