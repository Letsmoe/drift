package dev.letsmoe.drift.ui.screens.hidden

import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.Artist
import dev.letsmoe.drift.core.model.HiddenArtist
import dev.letsmoe.drift.core.model.HiddenSong
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.LocalBottomOverlayPadding
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.LocalSnackbarHostState
import dev.letsmoe.drift.ui.components.Cover
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.components.DetailTopBar
import dev.letsmoe.drift.ui.components.showWithUndo
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.theme.DriftTheme
import kotlinx.coroutines.launch

private const val EXIT_MS = 320
private const val EXIT_FADE_MS = 200
private const val SWIPE_BACKGROUND_ALPHA = 0.18f

/**
 * Songs and artists the user hid. A row is taken back by swiping it away or tapping Unhide; it
 * collapses out of the list and a snackbar offers to hide it again.
 */
@Composable
fun HiddenScreen(modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val hiddenState = container.hiddenState
    val navController = LocalNavController.current
    val snackbars = LocalSnackbarHostState.current
    val items by hiddenState.items.collectAsStateWithLifecycle()

    fun unhideSong(song: HiddenSong) {
        hiddenState.unhideSong(song.track.videoId)
        container.applicationScope.launch {
            snackbars.showWithUndo("${song.track.title} unhidden") { hiddenState.hideSong(song.track) }
        }
    }

    fun unhideArtist(artist: HiddenArtist) {
        hiddenState.unhideArtist(artist.id)
        container.applicationScope.launch {
            snackbars.showWithUndo("${artist.name} unhidden") {
                hiddenState.hideArtist(Artist(id = artist.id, name = artist.name))
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        DetailTopBar(title = "Hidden", onBack = { navController.popBackStack() })
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = LocalBottomOverlayPadding.current),
        ) {
            if (items.isEmpty) {
                item(key = "empty") { EmptyHidden(modifier = Modifier.animateItem()) }
            }
            if (items.songs.isNotEmpty()) {
                item(key = "songs-header") { SectionTitle("Songs", modifier = Modifier.animateItem()) }
                items(items.songs, key = { song -> "song-${song.track.videoId}" }) { song ->
                    SwipeToUnhide(onUnhide = { unhideSong(song) }) { unhide ->
                        SongRow(song = song, onUnhide = unhide)
                    }
                }
            }
            if (items.artists.isNotEmpty()) {
                item(key = "artists-header") { SectionTitle("Artists", modifier = Modifier.animateItem()) }
                items(items.artists, key = { artist -> "artist-${artist.id}" }) { artist ->
                    SwipeToUnhide(onUnhide = { unhideArtist(artist) }) { unhide ->
                        ArtistRow(artist = artist, onUnhide = unhide)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = DriftTheme.colors.textMuted,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun EmptyHidden(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(DriftIcons.Hidden.outline, contentDescription = null, tint = DriftTheme.colors.textMuted, modifier = Modifier.size(32.dp))
        Text("Nothing hidden", style = MaterialTheme.typography.titleMedium)
        Text(
            text = "Songs and artists you hide are never recommended or played on their own. Hide one from its menu.",
            style = MaterialTheme.typography.bodyMedium,
            color = DriftTheme.colors.textDim,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * A list row that is unhidden by a swipe in either direction. [content] gets the same action for
 * its Unhide button, so a tap and a swipe end the same way: the row collapses out of the list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LazyItemScope.SwipeToUnhide(onUnhide: () -> Unit, content: @Composable (unhide: () -> Unit) -> Unit) {
    val dismissState = rememberSwipeToDismissBoxState()
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(dismissState.currentValue) {
        if (dismissState.currentValue != SwipeToDismissBoxValue.Settled) {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            onUnhide()
        }
    }
    SwipeToDismissBox(
        state = dismissState,
        modifier = Modifier.animateItem(
            fadeOutSpec = tween(EXIT_FADE_MS),
            placementSpec = tween(EXIT_MS, easing = EmphasizedEasing),
        ),
        backgroundContent = { UnhideBackground() },
    ) {
        Box(modifier = Modifier.background(MaterialTheme.colorScheme.background)) {
            content(onUnhide)
        }
    }
}

@Composable
private fun UnhideBackground() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.primary.copy(alpha = SWIPE_BACKGROUND_ALPHA))
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Icon(DriftIcons.Hidden.filled, contentDescription = "Unhide", tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun SongRow(song: HiddenSong, onUnhide: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Cover(song.track.thumbnails, size = 48.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(song.track.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (song.track.artistNames.isNotEmpty()) {
                Text(
                    text = song.track.artistNames,
                    style = MaterialTheme.typography.bodySmall,
                    color = DriftTheme.colors.textDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        UnhideButton(onClick = onUnhide)
    }
}

@Composable
private fun ArtistRow(artist: HiddenArtist, onUnhide: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier.size(48.dp).clip(CircleShape).background(DriftTheme.colors.surfaceRaised),
            contentAlignment = Alignment.Center,
        ) {
            Icon(DriftIcons.Artist.outline, contentDescription = null, tint = DriftTheme.colors.textMuted)
        }
        Text(
            text = artist.name.ifEmpty { "Unknown artist" },
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        UnhideButton(onClick = onUnhide)
    }
}

@Composable
private fun UnhideButton(onClick: () -> Unit) {
    Text(
        text = "Unhide",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .pressScaleClickable(onClick = onClick)
            .clip(CircleShape)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}
