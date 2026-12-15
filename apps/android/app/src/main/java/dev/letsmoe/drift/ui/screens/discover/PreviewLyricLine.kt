package dev.letsmoe.drift.ui.screens.discover

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.Lyrics
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.discover.PreviewPlayback
import dev.letsmoe.drift.lyrics.LyricsState
import dev.letsmoe.drift.lyrics.activeLineIndex
import dev.letsmoe.drift.ui.LocalAppContainer

private const val LINE_SLIDE_MS = 520
private const val LINE_FADE_MS = 360
private const val SLIDE_DIVISOR = 3

/**
 * The line being sung, changing as the preview plays, for songs with synced lyrics. Nothing shows
 * for songs without lyrics, with plain ones, and for pages that are not playing: lyrics are only a
 * garnish here, so a miss or a failure stays silent and costs one request per page that played.
 */
@Composable
fun PreviewLyricLine(
    track: Track,
    isActive: Boolean,
    playback: State<PreviewPlayback>,
    modifier: Modifier = Modifier,
) {
    val container = LocalAppContainer.current
    val allowLrclib by container.settings.allowLrclibLyrics.collectAsStateWithLifecycle()
    val lyricsState by produceState<LyricsState?>(initialValue = null, track.videoId, isActive, allowLrclib) {
        if (!isActive) {
            return@produceState
        }
        value = container.lyricsRepository.load(track, allowLrclib)
    }
    val found = lyricsState
    if (found !is LyricsState.Found || !found.lyrics.synced) {
        return
    }
    SyncedLine(lyrics = found.lyrics, videoId = track.videoId, playback = playback, modifier = modifier)
}

@Composable
private fun SyncedLine(lyrics: Lyrics, videoId: String, playback: State<PreviewPlayback>, modifier: Modifier) {
    val lineText by remember(lyrics, videoId) {
        derivedStateOf { currentLine(lyrics, playback.value, videoId) }
    }
    AnimatedContent(
        targetState = lineText,
        transitionSpec = {
            val enter = slideInVertically(tween(LINE_SLIDE_MS)) { height -> height / SLIDE_DIVISOR } + fadeIn(tween(LINE_FADE_MS))
            val exit = slideOutVertically(tween(LINE_SLIDE_MS)) { height -> -height / SLIDE_DIVISOR } + fadeOut(tween(LINE_FADE_MS))
            enter togetherWith exit
        },
        modifier = modifier.heightIn(min = 24.dp),
        label = "previewLyricLine",
    ) { text ->
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.92f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun currentLine(lyrics: Lyrics, playback: PreviewPlayback, videoId: String): String {
    if (playback.videoId != videoId) {
        return ""
    }
    val index = activeLineIndex(lyrics.lines, playback.positionMs)
    if (index < 0) {
        return ""
    }
    return lyrics.lines[index].text
}
