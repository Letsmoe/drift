package dev.letsmoe.drift.ui.screens.era

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.era.EraGenres
import dev.letsmoe.drift.era.EraPalette
import dev.letsmoe.drift.era.EraSeedKind
import dev.letsmoe.drift.era.eraPalette
import dev.letsmoe.drift.era.eraPlayLabel
import dev.letsmoe.drift.era.eraPlayingLabel
import dev.letsmoe.drift.era.genreDecades
import dev.letsmoe.drift.era.playingEraDecade
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.LocalBottomOverlayPadding
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.appViewModel
import dev.letsmoe.drift.ui.components.DetailTopBar
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.theme.Canvas
import dev.letsmoe.drift.ui.theme.DriftTheme
import java.time.Year

private const val DEFAULT_DECADE = 1980
private const val BACKDROP_MS = 700
private const val BAR_SCROLL_THRESHOLD_PIXELS = 120
private const val BACKDROP_TOP_ALPHA = 0.55f
private const val BACKDROP_MIDDLE_ALPHA = 0.26f
private const val BUTTON_ENTER_MS = 380
private const val BUTTON_EXIT_MS = 220
private val BackdropHeight = 560.dp
private val TopBarClearance = 56.dp
private val ScrimHeight = 150.dp

/**
 * Era radio for a genre: slide to a decade, tap a genre, press play. Only songs of that decade
 * play, and autoplay keeps to it. (An artist's era radio is on the artist page.)
 */
@Composable
fun EraRadioScreen(modifier: Modifier = Modifier) {
    val viewModel = appViewModel { container -> GenreEraViewModel(container.playerController) }
    val navController = LocalNavController.current
    val scrollState = rememberScrollState()
    var decade by rememberSaveable { mutableIntStateOf(DEFAULT_DECADE) }
    var genre by rememberSaveable { mutableStateOf<String?>(null) }
    val palette = eraPalette(decade)
    Box(modifier = modifier.fillMaxSize()) {
        EraBackdrop(palette = palette)
        Column(modifier = Modifier.fillMaxSize().verticalScroll(scrollState).statusBarsPadding()) {
            Spacer(modifier = Modifier.height(TopBarClearance))
            EraHeader(modifier = Modifier.padding(horizontal = 20.dp))
            EraDecadeRow(
                decades = genreDecades(Year.now().value),
                initialDecade = decade,
                playingDecade = playingGenreDecade(genre),
                startingDecade = viewModel.startingDecade.collectAsStateWithLifecycle().value,
                onDecadeCentered = { centeredDecade -> decade = centeredDecade },
                modifier = Modifier.padding(top = 20.dp),
            )
            Text(
                text = "Genre",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 20.dp, top = 24.dp, bottom = 12.dp),
            )
            EraGenreGrid(
                genres = EraGenres,
                selectedGenre = genre,
                palette = palette,
                onSelect = { chosenGenre -> genre = chosenGenre },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(modifier = Modifier.height(LocalBottomOverlayPadding.current + 110.dp))
        }
        EraTopBar(scrollValue = scrollState.value, onBack = { navController.popBackStack() })
        EraPlayBar(
            genre = genre,
            decade = decade,
            palette = palette,
            viewModel = viewModel,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

/** The decade of the era radio of [genre] that the queue plays; null when it plays none. */
@Composable
private fun playingGenreDecade(genre: String?): Int? {
    if (genre == null) {
        return null
    }
    val queue by LocalAppContainer.current.playerController.queue.collectAsStateWithLifecycle()
    return playingEraDecade(queue.context, EraSeedKind.Genre, genre.lowercase())
}

@Composable
private fun EraHeader(modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = "Era radio", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Text(
            text = "Slide to a decade, then pick a genre.",
            style = MaterialTheme.typography.bodyMedium,
            color = DriftTheme.colors.textMuted,
        )
    }
}

/** The page's glow: the chosen decade's colours fade into the page background, and change with the decade. */
@Composable
private fun EraBackdrop(palette: EraPalette) {
    val top = animateColorAsState(eraColor(palette.top), tween(BACKDROP_MS, easing = EmphasizedEasing), label = "backdropTop")
    val bottom = animateColorAsState(eraColor(palette.bottom), tween(BACKDROP_MS, easing = EmphasizedEasing), label = "backdropBottom")
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Canvas)
            .drawBehind {
                val glowSize = Size(size.width, BackdropHeight.toPx())
                val brush = Brush.verticalGradient(
                    colors = listOf(
                        top.value.copy(alpha = BACKDROP_TOP_ALPHA),
                        bottom.value.copy(alpha = BACKDROP_MIDDLE_ALPHA),
                        Color.Transparent,
                    ),
                    endY = glowSize.height,
                )
                drawRect(brush = brush, size = glowSize)
            },
    )
}

/** A back button over the page; the bar turns solid and shows the title once the header scrolled away. */
@Composable
private fun EraTopBar(scrollValue: Int, onBack: () -> Unit) {
    val isScrolled = scrollValue > BAR_SCROLL_THRESHOLD_PIXELS
    var backgroundTarget = 0f
    if (isScrolled) {
        backgroundTarget = 1f
    }
    val backgroundAlpha by animateFloatAsState(backgroundTarget, label = "eraTopBarBackground")
    DetailTopBar(
        title = "Era radio",
        onBack = onBack,
        showTitle = isScrolled,
        modifier = Modifier.background(Canvas.copy(alpha = backgroundAlpha)),
    )
}

/** The play button, floating over a fade at the bottom, which comes up once a genre is picked. */
@Composable
private fun EraPlayBar(
    genre: String?,
    decade: Int,
    palette: EraPalette,
    viewModel: GenreEraViewModel,
    modifier: Modifier = Modifier,
) {
    val startingDecade by viewModel.startingDecade.collectAsStateWithLifecycle()
    val playingDecade = playingGenreDecade(genre)
    var shownGenre by rememberSaveable { mutableStateOf("") }
    if (genre != null) {
        shownGenre = genre
    }
    AnimatedVisibility(
        visible = genre != null,
        modifier = modifier,
        enter = slideInVertically(tween(BUTTON_ENTER_MS, easing = EmphasizedEasing)) { height -> height } +
            fadeIn(tween(BUTTON_ENTER_MS)) + scaleIn(tween(BUTTON_ENTER_MS, easing = EmphasizedEasing), initialScale = 0.9f),
        exit = slideOutVertically(tween(BUTTON_EXIT_MS, easing = EmphasizedEasing)) { height -> height } +
            fadeOut(tween(BUTTON_EXIT_MS)) + scaleOut(tween(BUTTON_EXIT_MS), targetScale = 0.9f),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Canvas.copy(alpha = 0.94f))))
                .padding(start = 20.dp, end = 20.dp, top = ScrimHeight / 4, bottom = LocalBottomOverlayPadding.current + 12.dp),
        ) {
            EraPlayButton(
                label = playLabel(shownGenre, decade, playingDecade),
                palette = palette,
                isStarting = startingDecade != null,
                onClick = { viewModel.start(shownGenre.lowercase(), decade) },
            )
        }
    }
}

private fun playLabel(genre: String, decade: Int, playingDecade: Int?): String {
    if (playingDecade == decade) {
        return eraPlayingLabel(genre, decade)
    }
    return eraPlayLabel(genre, decade)
}
