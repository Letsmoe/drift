package dev.letsmoe.drift.ui.player.lyrics

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.Lyrics
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.lyrics.LyricsState
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.components.SettingsSwitchRow
import dev.letsmoe.drift.ui.share.LocalOpenShareCard
import dev.letsmoe.drift.ui.share.ShareCardRequest
import dev.letsmoe.drift.ui.theme.DriftTheme

private const val STATE_FADE_MS = 300

/** Lyrics of [track] for the Now Playing stage: loading, synced or plain lines, or a message. */
@Composable
fun LyricsPanel(track: Track, tint: () -> Color, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val openShareCard = LocalOpenShareCard.current
    val repository = container.lyricsRepository
    val allowLrclib by container.settings.allowLrclibLyrics.collectAsStateWithLifecycle()
    var retryCount by remember { mutableIntStateOf(0) }
    val state by produceState<LyricsState>(
        initialValue = repository.cached(track, allowLrclib) ?: LyricsState.Loading,
        track.videoId,
        allowLrclib,
        retryCount,
    ) {
        val cached = repository.cached(track, allowLrclib)
        if (cached != null) {
            value = cached
            return@produceState
        }
        value = LyricsState.Loading
        value = repository.load(track, allowLrclib)
    }

    Crossfade(targetState = state, animationSpec = tween(STATE_FADE_MS), modifier = modifier, label = "lyricsState") { shown ->
        when (shown) {
            LyricsState.Loading -> LyricsLoading()
            is LyricsState.Found -> LyricsContent(
                lyrics = shown.lyrics,
                tint = tint(),
                onShareLine = { lineIndex ->
                    openShareCard(ShareCardRequest(track = track, lyrics = shown.lyrics, firstLineIndex = lineIndex))
                },
            )
            LyricsState.Missing -> LyricsMissing(
                allowLrclib = allowLrclib,
                onAllowLrclibChange = container.settings::setAllowLrclibLyrics,
            )
            LyricsState.Failed -> LyricsFailed(onRetry = { retryCount += 1 })
        }
    }
}

@Composable
private fun LyricsContent(lyrics: Lyrics, tint: Color, onShareLine: (Int) -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        LyricsLines(lyrics = lyrics, tint = tint, onShareLine = onShareLine, modifier = Modifier.weight(1f))
        if (lyrics.source.isNotEmpty()) {
            Text(
                text = "Source: ${lyrics.source}",
                style = MaterialTheme.typography.labelSmall,
                color = DriftTheme.colors.textDim,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun LyricsLoading() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp, color = Color.White)
    }
}

@Composable
private fun LyricsMissing(allowLrclib: Boolean, onAllowLrclibChange: (Boolean) -> Unit) {
    LyricsMessage(title = "No lyrics for this song") {
        SettingsSwitchRow(
            title = "Find synced lyrics on LRCLIB",
            description = "When YouTube has no timed lyrics, the song's title, artist, album and length are sent to lrclib.net.",
            isChecked = allowLrclib,
            onCheckedChange = onAllowLrclibChange,
        )
    }
}

@Composable
private fun LyricsFailed(onRetry: () -> Unit) {
    LyricsMessage(title = "Lyrics could not be loaded", detail = "Check your connection and try again.") {
        TextButton(onClick = onRetry) {
            Text("Try again")
        }
    }
}

@Composable
private fun LyricsMessage(title: String, detail: String? = null, extra: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (detail != null) {
            Text(
                text = detail,
                style = MaterialTheme.typography.bodyMedium,
                color = DriftTheme.colors.textMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        extra()
    }
}
