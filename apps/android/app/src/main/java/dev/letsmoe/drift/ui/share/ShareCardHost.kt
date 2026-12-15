package dev.letsmoe.drift.ui.share

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import dev.letsmoe.drift.core.model.Lyrics
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing

private const val OPEN_MS = 380
private const val CLOSE_MS = 260
private const val OPEN_START_SCALE = 0.94f
private const val SLIDE_DIVISOR = 10

/**
 * Asks for the share card editor of [track]. [lyrics] and [firstLineIndex] are given when the
 * user long-pressed a line in the lyrics view; the editor then starts with that line chosen.
 * Without lyrics the editor looks them up itself.
 */
data class ShareCardRequest(
    val track: Track,
    val lyrics: Lyrics? = null,
    val firstLineIndex: Int? = null,
)

/** Opens the share card editor over the app. */
val LocalOpenShareCard = staticCompositionLocalOf<(ShareCardRequest) -> Unit> { {} }

/**
 * Shows the share card editor for [request] while there is one, rising over the app and fading
 * away again. The last request stays in place while the editor animates out.
 */
@Composable
fun ShareCardHost(request: ShareCardRequest?, onClose: () -> Unit) {
    var shownRequest by remember { mutableStateOf(request) }
    if (request != null && request != shownRequest) {
        shownRequest = request
    }
    AnimatedVisibility(
        visible = request != null,
        enter = fadeIn(tween(OPEN_MS / 2)) +
            slideInVertically(tween(OPEN_MS, easing = EmphasizedEasing)) { fullHeight -> fullHeight / SLIDE_DIVISOR } +
            scaleIn(tween(OPEN_MS, easing = EmphasizedEasing), initialScale = OPEN_START_SCALE),
        exit = fadeOut(tween(CLOSE_MS)) +
            slideOutVertically(tween(CLOSE_MS, easing = EmphasizedEasing)) { fullHeight -> fullHeight / SLIDE_DIVISOR },
    ) {
        val current = shownRequest
        if (current != null) {
            Box(modifier = Modifier.fillMaxSize()) {
                ShareCardEditor(request = current, onClose = onClose)
            }
        }
    }
}
