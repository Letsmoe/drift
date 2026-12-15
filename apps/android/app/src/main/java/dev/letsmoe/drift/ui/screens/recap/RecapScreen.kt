package dev.letsmoe.drift.ui.screens.recap

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.Recap
import dev.letsmoe.drift.core.model.RecapPeriod
import dev.letsmoe.drift.core.model.bestFor
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.appViewModel
import dev.letsmoe.drift.ui.components.DetailTopBar
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.player.rememberCoverColor
import dev.letsmoe.drift.ui.screens.common.LoadState
import dev.letsmoe.drift.ui.screens.common.LoadStateContent
import dev.letsmoe.drift.ui.theme.SoftAccent
import dev.letsmoe.drift.ui.theme.Canvas

private const val PERIOD_SLIDE_MS = 420
private const val PERIOD_FADE_IN_MS = 260
private const val PERIOD_FADE_OUT_MS = 140
private const val PERIOD_SLIDE_DIVISOR = 5
private const val TINT_FADE_STOP = 0.55f
private const val ACCENT_WHITE_MIX = 0.6f
private const val COVER_REQUEST_PIXELS = 256

/**
 * The listening recap: a period switcher over the week, month and year, each with hours
 * listened, a chart per day or month and the top songs, artists and albums. The page is tinted
 * from the cover of the top song of the period on show.
 */
@Composable
fun RecapScreen(modifier: Modifier = Modifier) {
    val viewModel = appViewModel { container -> RecapViewModel(container.core) }
    val navController = LocalNavController.current
    val period by viewModel.period.collectAsStateWithLifecycle()
    val states by viewModel.states.collectAsStateWithLifecycle()

    val coverUrl = topCoverUrl(states.getValue(period))
    val tint by rememberCoverColor(coverUrl)
    val accent = recapAccent(tint, hasCover = coverUrl != null)

    Column(
        modifier = modifier
            .fillMaxSize()
            .drawBehind { drawRect(tintBackdrop(tint, size.height)) },
    ) {
        DetailTopBar(title = "Recap", onBack = { navController.popBackStack() })
        PeriodSwitcher(
            selected = period,
            accent = accent,
            onSelect = viewModel::select,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        AnimatedContent(
            targetState = period,
            transitionSpec = { periodTransition() },
            label = "recapPeriod",
            modifier = Modifier.weight(1f),
        ) { shownPeriod ->
            LoadStateContent(
                state = states.getValue(shownPeriod),
                onRetry = { viewModel.retry(shownPeriod) },
            ) { recap ->
                RecapContent(recap = recap, period = shownPeriod, accent = accent)
            }
        }
    }
}

/** The cover URL of the top song of a loaded recap; null while loading or without listening. */
private fun topCoverUrl(state: LoadState<Recap>): String? {
    if (state !is LoadState.Content) {
        return null
    }
    val topSong = state.data.topSongs.firstOrNull()
    if (topSong == null) {
        return null
    }
    return topSong.track.thumbnails.bestFor(COVER_REQUEST_PIXELS)?.url
}

private fun tintBackdrop(tint: Color, height: Float): Brush =
    Brush.verticalGradient(
        0f to tint,
        TINT_FADE_STOP to Canvas,
        1f to Canvas,
        endY = height,
    )

/** A lighter, livelier version of the dark cover tint for bars, indicators and highlights. */
private fun recapAccent(tint: Color, hasCover: Boolean): Color {
    if (!hasCover) {
        return SoftAccent
    }
    return lerp(tint, Color.White, ACCENT_WHITE_MIX)
}

/** A later period slides in from the right, an earlier one from the left; both cross-fade. */
private fun AnimatedContentTransitionScope<RecapPeriod>.periodTransition(): ContentTransform {
    var direction = 1
    if (targetState.ordinal < initialState.ordinal) {
        direction = -1
    }
    val slideSpec = tween<IntOffset>(PERIOD_SLIDE_MS, easing = EmphasizedEasing)
    val enter = slideInHorizontally(slideSpec) { fullWidth -> direction * fullWidth / PERIOD_SLIDE_DIVISOR } +
        fadeIn(tween(PERIOD_FADE_IN_MS, delayMillis = PERIOD_FADE_OUT_MS))
    val exit = slideOutHorizontally(slideSpec) { fullWidth -> -direction * fullWidth / PERIOD_SLIDE_DIVISOR } +
        fadeOut(tween(PERIOD_FADE_OUT_MS))
    return enter togetherWith exit
}

private const val SWITCHER_HEIGHT_DP = 40
private const val SWITCHER_INSET_DP = 3

/** Week, Month and Year as one pill; a highlight glides to the chosen one. */
@Composable
private fun PeriodSwitcher(
    selected: RecapPeriod,
    accent: Color,
    onSelect: (RecapPeriod) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(SWITCHER_HEIGHT_DP.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.08f)),
    ) {
        val segmentWidth = maxWidth / RecapPeriod.entries.size
        val highlightOffset by animateDpAsState(
            targetValue = segmentWidth * selected.ordinal,
            animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
            label = "switcherHighlight",
        )
        Box(
            modifier = Modifier
                .offset(x = highlightOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .padding(SWITCHER_INSET_DP.dp)
                .clip(CircleShape)
                .background(accent),
        )
        Row(modifier = Modifier.fillMaxSize()) {
            for (period in RecapPeriod.entries) {
                PeriodSegment(
                    period = period,
                    isSelected = period == selected,
                    onClick = { onSelect(period) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun PeriodSegment(period: RecapPeriod, isSelected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var targetColor = MaterialTheme.colorScheme.onSurface
    if (isSelected) {
        targetColor = Canvas
    }
    val textColor by animateColorAsState(targetColor, tween(PERIOD_FADE_IN_MS), label = "segmentText")
    Box(
        modifier = modifier
            .fillMaxHeight()
            .pressScaleClickable(onClick = onClick)
            .clip(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = period.title, style = MaterialTheme.typography.labelLarge, color = textColor)
    }
}
