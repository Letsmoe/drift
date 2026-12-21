package dev.letsmoe.drift.ui.player.lyrics

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.Lyrics
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.lyrics.LRCLIB_PRIVACY_NOTE
import dev.letsmoe.drift.lyrics.LyricsState
import dev.letsmoe.drift.lyrics.shouldOfferLrclib
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.components.SettingsSwitchRow
import dev.letsmoe.drift.ui.share.LocalOpenShareCard
import dev.letsmoe.drift.ui.share.ShareCardRequest
import dev.letsmoe.drift.ui.theme.DriftTheme
import dev.letsmoe.drift.ui.theme.driftSwitchColors

private const val STATE_FADE_MS = 300
private const val OFFER_SWITCH_SCALE = 0.8f

/**
 * Lyrics of [track] for the Now Playing stage: loading, synced or plain lines, or a message.
 * With [followsOnly] synced lines cannot be dragged (see [LyricsLines]).
 */
@Composable
fun LyricsPanel(track: Track, tint: () -> Color, modifier: Modifier = Modifier, followsOnly: Boolean = false) {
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
                followsOnly = followsOnly,
                offerLrclib = shouldOfferLrclib(shown.lyrics, allowLrclib),
                onAllowLrclib = container.settings::setAllowLrclibLyrics,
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
private fun LyricsContent(
    lyrics: Lyrics,
    tint: Color,
    followsOnly: Boolean,
    offerLrclib: Boolean,
    onAllowLrclib: (Boolean) -> Unit,
    onShareLine: (Int) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        LyricsLines(
            lyrics = lyrics,
            tint = tint,
            onShareLine = onShareLine,
            followsOnly = followsOnly,
            modifier = Modifier.weight(1f),
        )
        if (lyrics.source.isNotEmpty()) {
            Text(
                text = "Source: ${lyrics.source}",
                style = MaterialTheme.typography.labelSmall,
                color = DriftTheme.colors.textDim,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
        if (offerLrclib) {
            LrclibOffer(onAllow = { onAllowLrclib(true) })
        }
    }
}

/** A small switch under plain lyrics; turning it on is the same opt-in as the one in Settings. */
@Composable
private fun LrclibOffer(onAllow: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = false, role = Role.Switch, onValueChange = { onAllow() })
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Get synced lyrics from LRCLIB",
                style = MaterialTheme.typography.labelMedium,
                color = DriftTheme.colors.textMuted,
            )
            Text(
                text = LRCLIB_PRIVACY_NOTE,
                style = MaterialTheme.typography.labelSmall,
                color = DriftTheme.colors.textDim,
            )
        }
        Switch(checked = false, onCheckedChange = null, colors = driftSwitchColors(), modifier = Modifier.scale(OFFER_SWITCH_SCALE))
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
            description = LRCLIB_PRIVACY_NOTE,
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
