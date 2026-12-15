package dev.letsmoe.drift.ui.share

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.AppContainer
import dev.letsmoe.drift.core.model.LyricLine
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.lyrics.LyricsState
import dev.letsmoe.drift.share.CardFormat
import dev.letsmoe.drift.share.LineSelection
import dev.letsmoe.drift.share.ShareFiles
import dev.letsmoe.drift.share.selectedTexts
import dev.letsmoe.drift.share.selectionOf
import dev.letsmoe.drift.share.toggleLine
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.theme.Canvas
import dev.letsmoe.drift.ui.theme.DriftTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val REVEAL_MS = 520
private const val ASSETS_FADE_MS = 360

/** Where the lyrics of the card's song stand: still being looked up, there, or there are none. */
internal sealed interface ShareLyrics {
    data object Loading : ShareLyrics

    data class Ready(val lines: List<LyricLine>) : ShareLyrics

    data object None : ShareLyrics
}

/**
 * Full-screen editor: a live preview of the card in swipeable styles, the lines of the song to put
 * on it and the button that renders it as an image and opens the share sheet.
 */
@Composable
internal fun ShareCardEditor(request: ShareCardRequest, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val track = request.track
    val context = LocalContext.current
    val lyrics by produceLyrics(request)
    val assets by produceState<ShareCardAssets?>(initialValue = null, track.videoId) {
        value = loadShareCardAssets(context, track)
    }
    var selection by remember { mutableStateOf(initialSelection(request)) }
    var format by remember { mutableStateOf(CardFormat.Story) }
    val pagerState = rememberPagerState(pageCount = { ShareCardStyle.entries.size })
    val reveal = remember { Animatable(0f) }

    LaunchedEffect(selection) {
        reveal.snapTo(0f)
        reveal.animateTo(1f, tween(REVEAL_MS, easing = EmphasizedEasing))
    }

    val chosenLines = chosenTexts(lyrics, selection)
    val loadedAssets = assets
    val spec = ShareCardSpec(
        style = ShareCardStyle.entries[pagerState.currentPage],
        title = track.title,
        artists = track.artistNames,
        lines = chosenLines,
        assets = loadedAssets ?: EmptyShareCardAssets,
    )
    val shareAction = rememberShareAction(track, spec, format)
    val previewAlpha by animateFloatAsState(
        targetValue = if (loadedAssets == null) 0f else 1f,
        animationSpec = tween(ASSETS_FADE_MS),
        label = "previewAlpha",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Canvas)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        EditorTopBar(isSharing = shareAction.isSharing, onClose = onClose, onShare = shareAction.start)
        CardPreview(
            pagerState = pagerState,
            spec = spec,
            format = format,
            reveal = { reveal.value },
            modifier = Modifier
                .weight(1f)
                .graphicsLayer { alpha = previewAlpha },
        )
        PreviewControls(pagerState = pagerState, format = format, onFormatChange = { picked -> format = picked })
        LyricPicker(
            lyrics = lyrics,
            selection = selection,
            onToggleLine = { index ->
                val ready = lyrics
                if (ready is ShareLyrics.Ready) {
                    selection = toggleLine(ready.lines, selection, index)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(LYRIC_PICKER_HEIGHT),
        )
    }
}

// A long-pressed line in the lyrics view arrives with the lyrics, so the card can start with it.
private fun initialSelection(request: ShareCardRequest): LineSelection? {
    val lyrics = request.lyrics
    val lineIndex = request.firstLineIndex
    if (lyrics == null || lineIndex == null) {
        return null
    }
    return selectionOf(lyrics.lines, lineIndex)
}

private fun chosenTexts(lyrics: ShareLyrics, selection: LineSelection?): List<String> {
    if (lyrics !is ShareLyrics.Ready || selection == null) {
        return emptyList()
    }
    return selectedTexts(lyrics.lines, selection)
}

@Composable
private fun EditorTopBar(isSharing: Boolean, onClose: () -> Unit, onShare: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) {
            Icon(DriftIcons.Close.outline, contentDescription = "Close")
        }
        Text(
            text = "Share card",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        ShareButton(isSharing = isSharing, onClick = onShare)
    }
}

@Composable
private fun ShareButton(isSharing: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .height(40.dp)
            .pressScaleClickable(onClick = onClick)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (isSharing) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        } else {
            Icon(
                DriftIcons.Share.outline,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onPrimary,
            )
        }
        Text(
            text = "Share",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

/** What the share button does and whether it is busy. */
private class ShareAction(val isSharing: Boolean, val start: () -> Unit)

// Renders the card off the main thread, writes it to the cache and opens the share sheet.
@Composable
private fun rememberShareAction(track: Track, spec: ShareCardSpec, format: CardFormat): ShareAction {
    val context = LocalContext.current
    val fontFamilyResolver = LocalFontFamilyResolver.current
    val scope = rememberCoroutineScope()
    val shareFiles = remember(context) { ShareFiles(context) }
    var isSharing by remember { mutableStateOf(false) }
    LaunchedEffect(shareFiles) {
        withContext(Dispatchers.IO) { shareFiles.removeOldFiles() }
    }
    val currentSpec by rememberUpdatedState(spec)
    val currentFormat by rememberUpdatedState(format)
    val start = {
        if (!isSharing) {
            isSharing = true
            scope.launch {
                try {
                    val imageUri = withContext(Dispatchers.Default) {
                        val image = renderShareCard(currentSpec, currentFormat, fontFamilyResolver)
                        shareFiles.write(image)
                    }
                    shareFiles.share(imageUri, track)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (failure: Exception) {
                    Toast.makeText(context, "Could not make the card", Toast.LENGTH_SHORT).show()
                } finally {
                    isSharing = false
                }
            }
        }
    }
    return ShareAction(isSharing = isSharing, start = start)
}

// The lyrics the request brought along, or the cached or freshly looked up ones.
@Composable
private fun produceLyrics(request: ShareCardRequest): State<ShareLyrics> {
    val container = LocalAppContainer.current
    val allowLrclib by container.settings.allowLrclibLyrics.collectAsStateWithLifecycle()
    return produceState<ShareLyrics>(initialValue = initialLyrics(request), request.track.videoId, allowLrclib) {
        if (request.lyrics == null) {
            value = lookUpLyrics(container, request.track, allowLrclib)
        }
    }
}

private fun initialLyrics(request: ShareCardRequest): ShareLyrics {
    val lyrics = request.lyrics
    if (lyrics == null) {
        return ShareLyrics.Loading
    }
    return lyricsOrNone(lyrics.lines)
}

private fun lyricsOrNone(lines: List<LyricLine>): ShareLyrics {
    if (lines.isEmpty()) {
        return ShareLyrics.None
    }
    return ShareLyrics.Ready(lines)
}

// Takes what the lyrics view already loaded, so another song's lookup does not push it out of that cache.
private suspend fun lookUpLyrics(container: AppContainer, track: Track, allowLrclib: Boolean): ShareLyrics {
    val cached = container.lyricsRepository.cached(track, allowLrclib)
    if (cached is LyricsState.Found) {
        return lyricsOrNone(cached.lyrics.lines)
    }
    if (cached != null) {
        return ShareLyrics.None
    }
    try {
        val lyrics = container.core.trackLyrics(track, allowLrclib)
        if (lyrics == null) {
            return ShareLyrics.None
        }
        return lyricsOrNone(lyrics.lines)
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (failure: Exception) {
        return ShareLyrics.None
    }
}
