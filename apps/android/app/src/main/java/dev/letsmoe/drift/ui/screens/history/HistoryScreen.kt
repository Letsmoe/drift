package dev.letsmoe.drift.ui.screens.history

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.HistoryEntry
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.LocalBottomOverlayPadding
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.appViewModel
import dev.letsmoe.drift.ui.components.DetailTopBar
import dev.letsmoe.drift.ui.components.EnsureRatings
import dev.letsmoe.drift.ui.components.LoadingMoreFooter
import dev.letsmoe.drift.ui.components.OnNearEnd
import dev.letsmoe.drift.ui.components.TrackRow
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.openRecap
import dev.letsmoe.drift.ui.screens.common.LoadStateContent
import dev.letsmoe.drift.ui.theme.Canvas
import dev.letsmoe.drift.ui.theme.DriftTheme
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private const val HISTORY_CONTEXT = "history"
private const val STICKY_HEADER_ALPHA = 0.94f

/** Everything that was played, newest first, grouped by day. Tapping a row plays that song again. */
@Composable
fun HistoryScreen(modifier: Modifier = Modifier) {
    val viewModel = appViewModel { container -> HistoryViewModel(container.core) }
    val navController = LocalNavController.current
    val state by viewModel.state.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize()) {
        DetailTopBar(title = "History", onBack = { navController.popBackStack() }) {
            IconButton(onClick = navController::openRecap) {
                Icon(DriftIcons.Chart.outline, contentDescription = "Recap")
            }
        }
        LoadStateContent(state = state, onRetry = viewModel::retry) {
            HistoryList(viewModel = viewModel)
        }
    }
}

@Composable
private fun HistoryList(viewModel: HistoryViewModel) {
    val listState = rememberLazyListState()
    val entries by viewModel.entryPager.entries.collectAsStateWithLifecycle()
    val hasMore by viewModel.entryPager.hasMore.collectAsStateWithLifecycle()
    val isLoadingMore by viewModel.entryPager.isLoadingMore.collectAsStateWithLifecycle()
    val zone = remember { ZoneId.systemDefault() }
    val locale = remember { Locale.getDefault() }
    val timeFormatter = remember(locale) { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale) }
    val days = remember(entries) { groupHistoryByDay(entries, zone) }
    val today = remember(entries) { LocalDate.now(zone) }

    listState.OnNearEnd(isEnabled = hasMore, onNearEnd = viewModel.entryPager::loadMore)
    EnsureRatings(remember(entries) { entries.map { entry -> entry.track } })

    if (entries.isEmpty()) {
        EmptyHistory()
        return
    }
    LazyColumn(state = listState, contentPadding = PaddingValues(bottom = LocalBottomOverlayPadding.current)) {
        for (day in days) {
            dayItems(day = day, today = today, zone = zone, locale = locale, timeFormatter = timeFormatter)
        }
        if (isLoadingMore) {
            item(key = "loading-more") { LoadingMoreFooter() }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun LazyListScope.dayItems(
    day: HistoryDay,
    today: LocalDate,
    zone: ZoneId,
    locale: Locale,
    timeFormatter: DateTimeFormatter,
) {
    stickyHeader(key = "day-${day.date}") {
        DayHeader(label = historyDayLabel(day.date, today, locale), modifier = Modifier.animateItem())
    }
    items(day.entries, key = { entry -> "play-${entry.playId}" }) { entry ->
        HistoryRow(
            entry = entry,
            subtitle = historyEntrySubtitle(entry, zone, timeFormatter),
            modifier = Modifier.animateItem(),
        )
    }
}

@Composable
private fun DayHeader(label: String, modifier: Modifier = Modifier) {
    Text(
        text = label,
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier
            .fillMaxWidth()
            .background(Canvas.copy(alpha = STICKY_HEADER_ALPHA))
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
    )
}

@Composable
private fun HistoryRow(entry: HistoryEntry, subtitle: String, modifier: Modifier = Modifier) {
    val playerController = LocalAppContainer.current.playerController
    // History runs newest first, so the entries around a row are not what should follow it:
    // the song plays alone and autoplay continues from it.
    TrackRow(
        track = entry.track,
        kind = entry.kind,
        subtitle = subtitle,
        onClick = {
            playerController.playOrToggle(
                track = entry.track,
                context = HISTORY_CONTEXT,
                kind = entry.kind,
            )
        },
        modifier = modifier,
    )
}

@Composable
private fun EmptyHistory() {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(DriftIcons.Clock.outline, contentDescription = null, tint = DriftTheme.colors.textDim)
        Text(
            text = "Songs you play will show up here, day by day.",
            style = MaterialTheme.typography.bodyMedium,
            color = DriftTheme.colors.textDim,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}
