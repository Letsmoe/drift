package dev.letsmoe.drift.ui.screens.era

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.era.EraSeedKind
import dev.letsmoe.drift.era.playingEraDecade
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.appViewModel
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.screens.common.LoadState
import dev.letsmoe.drift.ui.theme.Canvas
import dev.letsmoe.drift.ui.theme.DriftTheme

private const val OPEN_MS = 340
private const val OPEN_FADE_MS = 200
private const val CLOSE_MS = 240
private const val CLOSE_FADE_MS = 120
private const val COLOR_MS = 220

/** The artist page's "Era radio" pill: light while the decade picker below it is open. */
@Composable
fun EraRadioPill(isOpen: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    var backgroundTarget = DriftTheme.colors.surfaceRaised
    var contentTarget = MaterialTheme.colorScheme.onSurface
    var iconTarget = MaterialTheme.colorScheme.primary
    if (isOpen) {
        backgroundTarget = MaterialTheme.colorScheme.onSurface
        contentTarget = Canvas
        iconTarget = Canvas
    }
    val background by animateColorAsState(backgroundTarget, tween(COLOR_MS, easing = EmphasizedEasing), label = "eraPillBackground")
    val content by animateColorAsState(contentTarget, tween(COLOR_MS, easing = EmphasizedEasing), label = "eraPillContent")
    val icon by animateColorAsState(iconTarget, tween(COLOR_MS, easing = EmphasizedEasing), label = "eraPillIcon")
    Row(
        modifier = modifier
            .pressScaleClickable(onClick = onToggle)
            .clip(CircleShape)
            .background(background)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(DriftIcons.Calendar.outline, contentDescription = null, tint = icon, modifier = Modifier.size(20.dp))
        Text(text = "Era radio", style = MaterialTheme.typography.labelLarge, color = content)
    }
}

/**
 * The decade chips under the artist's action pills. The decades are the ones the artist released
 * in; choosing one replaces the queue with songs of that decade, and the chip of the radio that
 * plays stays light.
 */
@Composable
fun ArtistEraPanel(artistId: String, artistName: String, isOpen: Boolean, modifier: Modifier = Modifier) {
    val viewModel = appViewModel(key = "era-$artistId") { container ->
        ArtistEraViewModel(container.core, container.playerController, artistId)
    }
    LaunchedEffect(isOpen) {
        if (isOpen) {
            viewModel.load()
        }
    }
    AnimatedVisibility(
        visible = isOpen,
        modifier = modifier,
        enter = expandVertically(tween(OPEN_MS, easing = EmphasizedEasing)) + fadeIn(tween(OPEN_FADE_MS)),
        exit = shrinkVertically(tween(CLOSE_MS, easing = EmphasizedEasing)) + fadeOut(tween(CLOSE_FADE_MS)),
    ) {
        Column(modifier = Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Songs from one decade, then more like them",
                style = MaterialTheme.typography.bodySmall,
                color = DriftTheme.colors.textDim,
            )
            ArtistDecades(viewModel = viewModel, artistId = artistId, artistName = artistName)
        }
    }
}

@Composable
private fun ArtistDecades(viewModel: ArtistEraViewModel, artistId: String, artistName: String) {
    val decadesState by viewModel.decades.collectAsStateWithLifecycle()
    val startingDecade by viewModel.startingDecade.collectAsStateWithLifecycle()
    val queue by LocalAppContainer.current.playerController.queue.collectAsStateWithLifecycle()
    when (val state = decadesState) {
        LoadState.Loading -> MutedLine("Reading their releases…")
        is LoadState.Error -> EraChip(label = "Try again", isSelected = false, onClick = viewModel::retry)
        is LoadState.Content -> {
            if (state.data.isEmpty()) {
                MutedLine("No release years to build an era from.")
                return
            }
            DecadeChips(
                decades = state.data,
                selectedDecade = playingEraDecade(queue.context, EraSeedKind.Artist, artistId),
                startingDecade = startingDecade,
                onSelect = { decade -> viewModel.start(artistName, decade) },
            )
        }
    }
}

@Composable
private fun MutedLine(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = DriftTheme.colors.textMuted)
}
