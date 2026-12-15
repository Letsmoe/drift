package dev.letsmoe.drift.ui.screens.vibe

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.core.model.Vibe
import dev.letsmoe.drift.core.model.VibeMix
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.appViewModel
import dev.letsmoe.drift.ui.components.EnsureRatings
import dev.letsmoe.drift.ui.components.ErrorState
import dev.letsmoe.drift.ui.components.PlayShuffleButtons
import dev.letsmoe.drift.ui.components.Skeleton
import dev.letsmoe.drift.ui.components.TrackRow
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.screens.common.LoadState
import dev.letsmoe.drift.ui.screens.detail.DetailScaffold
import dev.letsmoe.drift.ui.screens.detail.detailListPadding
import dev.letsmoe.drift.ui.theme.DriftTheme
import dev.letsmoe.drift.vibe.trackEnterDelayMillis
import dev.letsmoe.drift.vibe.vibeContext
import dev.letsmoe.drift.vibe.vibeTitle
import kotlinx.coroutines.delay

private const val SKELETON_ROWS = 8
private const val ROW_ENTER_MS = 360
private const val ROW_RISE_DP = 12
private const val ANIMATED_ROWS = 14

/**
 * A mix made from a mood: a header in the vibe's colours, Play and Shuffle, and about 40 songs
 * built from YouTube Music and the user's own taste. The songs appear one after another.
 */
@Composable
fun VibeScreen(phrase: String, modifier: Modifier = Modifier) {
    val viewModel = appViewModel(key = "vibe:$phrase") { container -> VibeViewModel(container.core, phrase) }
    val vibe by viewModel.vibe.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val title = titleOf(vibe, phrase)
    // Songs that already appeared stay put when they scroll away and come back.
    val revealed = remember { mutableSetOf<String>() }
    DetailScaffold(title = title, listState = listState, modifier = modifier, titleScrollThreshold = 160.dp) {
        LazyColumn(state = listState, contentPadding = detailListPadding()) {
            item(key = "header") { VibeHeader(title = title, vibe = vibe, songCount = tracksOf(state)?.size) }
            vibeBody(phrase = phrase, state = state, revealed = revealed, onRetry = viewModel::retry)
        }
    }
}

private fun titleOf(vibe: Vibe?, phrase: String): String {
    if (vibe == null || vibe.name.isEmpty()) {
        return vibeTitle(phrase)
    }
    return vibe.name
}

private fun tracksOf(state: LoadState<VibeMix>): List<Track>? {
    if (state is LoadState.Content) {
        return state.data.tracks
    }
    return null
}

private fun LazyListScope.vibeBody(
    phrase: String,
    state: LoadState<VibeMix>,
    revealed: MutableSet<String>,
    onRetry: () -> Unit,
) {
    when (state) {
        LoadState.Loading -> skeletonRows()
        is LoadState.Error -> item(key = "error") {
            ErrorState(message = state.message, onRetry = onRetry, modifier = Modifier.height(280.dp))
        }
        is LoadState.Content -> mixRows(phrase, state.data.tracks, revealed)
    }
}

private fun LazyListScope.skeletonRows() {
    items(SKELETON_ROWS, key = { index -> "skeleton-$index" }) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Skeleton(modifier = Modifier.size(48.dp))
            Skeleton(modifier = Modifier.weight(1f).height(40.dp))
        }
    }
}

private fun LazyListScope.mixRows(phrase: String, tracks: List<Track>, revealed: MutableSet<String>) {
    if (tracks.isEmpty()) {
        item(key = "empty") { EmptyMix() }
        return
    }
    item(key = "actions") { VibeActions(phrase = phrase, tracks = tracks) }
    itemsIndexed(tracks, key = { _, track -> track.videoId }) { index, track ->
        VibeTrackRow(phrase = phrase, tracks = tracks, track = track, index = index, revealed = revealed)
    }
}

@Composable
private fun EmptyMix() {
    Text(
        text = "No songs found for that mood.",
        style = MaterialTheme.typography.bodyMedium,
        color = DriftTheme.colors.textDim,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(48.dp),
    )
}

/** Play and Shuffle: Play pauses or resumes when this mix is the one playing. */
@Composable
private fun VibeActions(phrase: String, tracks: List<Track>) {
    val playerController = LocalAppContainer.current.playerController
    PlayShuffleButtons(
        onPlay = {
            if (playerController.isContextCurrent(vibeContext(phrase))) {
                playerController.toggle()
            } else {
                playerController.playVibe(phrase, tracks)
            }
        },
        onShuffle = { playerController.shuffleVibe(phrase, tracks) },
    )
}

/** A song of the mix; the first ones fade in and rise one after another when the mix arrives. */
@Composable
private fun VibeTrackRow(
    phrase: String,
    tracks: List<Track>,
    track: Track,
    index: Int,
    revealed: MutableSet<String>,
) {
    val playerController = LocalAppContainer.current.playerController
    EnsureRatings(listOf(track))
    val isShownAlready = index >= ANIMATED_ROWS || track.videoId in revealed
    val progress = remember { Animatable(if (isShownAlready) 1f else 0f) }
    val risePixels = with(LocalDensity.current) { ROW_RISE_DP.dp.toPx() }
    LaunchedEffect(track.videoId) {
        if (progress.value < 1f) {
            delay(trackEnterDelayMillis(index))
            progress.animateTo(1f, tween(ROW_ENTER_MS, easing = EmphasizedEasing))
        }
        revealed.add(track.videoId)
    }
    TrackRow(
        track = track,
        modifier = Modifier.graphicsLayer {
            alpha = progress.value
            translationY = (1f - progress.value) * risePixels
        },
        onClick = { playerController.playVibe(phrase, tracks, index, track) },
    )
}
