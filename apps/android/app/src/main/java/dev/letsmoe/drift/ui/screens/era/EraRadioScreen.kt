package dev.letsmoe.drift.ui.screens.era

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.era.EraGenres
import dev.letsmoe.drift.era.EraSeedKind
import dev.letsmoe.drift.era.genreDecades
import dev.letsmoe.drift.era.playingEraDecade
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.appViewModel
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.screens.detail.DetailScaffold
import dev.letsmoe.drift.ui.screens.detail.detailListPadding
import dev.letsmoe.drift.ui.theme.DriftTheme
import java.time.Year

private const val OPEN_MS = 340
private const val OPEN_FADE_MS = 200
private const val CLOSE_MS = 240
private const val CLOSE_FADE_MS = 120
private val TopBarClearance = 64.dp

/**
 * Era radio for a genre: pick the genre, then a decade, and songs of that decade play, with autoplay
 * keeping to it. (An artist's era radio is on the artist page.)
 */
@Composable
fun EraRadioScreen(modifier: Modifier = Modifier) {
    val viewModel = appViewModel { container -> GenreEraViewModel(container.playerController) }
    val listState = rememberLazyListState()
    DetailScaffold(title = "Era radio", listState = listState, modifier = modifier, titleScrollThreshold = 40.dp) {
        LazyColumn(state = listState, contentPadding = detailListPadding()) {
            item { GenreEraPicker(viewModel = viewModel) }
        }
    }
}

@Composable
private fun GenreEraPicker(viewModel: GenreEraViewModel) {
    var genre by rememberSaveable { mutableStateOf<String?>(null) }
    val startingDecade by viewModel.startingDecade.collectAsStateWithLifecycle()
    val queue by LocalAppContainer.current.playerController.queue.collectAsStateWithLifecycle()
    val decades = genreDecades(Year.now().value)
    Column(
        modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = TopBarClearance),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text = "Era radio", style = MaterialTheme.typography.headlineMedium)
        Text(
            text = "Pick a genre, then a decade. Only songs released then play, and autoplay keeps to it.",
            style = MaterialTheme.typography.bodyMedium,
            color = DriftTheme.colors.textMuted,
        )
        Text(text = "Genre", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((index, name) in EraGenres.withIndex()) {
                EraChip(
                    label = name,
                    isSelected = name == genre,
                    enterIndex = index,
                    onClick = { genre = name },
                )
            }
        }
        AnimatedVisibility(
            visible = genre != null,
            enter = expandVertically(tween(OPEN_MS, easing = EmphasizedEasing)) + fadeIn(tween(OPEN_FADE_MS)),
            exit = shrinkVertically(tween(CLOSE_MS, easing = EmphasizedEasing)) + fadeOut(tween(CLOSE_FADE_MS)),
        ) {
            val chosenGenre = genre.orEmpty()
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Decade",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
                DecadeChips(
                    decades = decades,
                    selectedDecade = playingEraDecade(queue.context, EraSeedKind.Genre, chosenGenre.lowercase()),
                    startingDecade = startingDecade,
                    onSelect = { decade -> viewModel.start(chosenGenre.lowercase(), decade) },
                )
            }
        }
    }
}
