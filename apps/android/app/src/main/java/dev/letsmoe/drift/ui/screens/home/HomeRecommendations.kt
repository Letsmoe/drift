package dev.letsmoe.drift.ui.screens.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.Reason
import dev.letsmoe.drift.core.model.RecommendedItem
import dev.letsmoe.drift.core.model.RecommendedRow
import dev.letsmoe.drift.core.model.Track
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.components.DaypartGlyph
import dev.letsmoe.drift.ui.components.DeepCutGlyph
import dev.letsmoe.drift.ui.components.MediaCard
import dev.letsmoe.drift.ui.components.MediaCardSize
import dev.letsmoe.drift.ui.components.SectionHeader
import dev.letsmoe.drift.ui.components.ShelfRow
import dev.letsmoe.drift.ui.components.SongTile
import dev.letsmoe.drift.ui.components.TrackActionSheet
import dev.letsmoe.drift.ui.components.moreOfThisPulse
import dev.letsmoe.drift.ui.components.rememberIsDismissed
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing

private const val FEED_CONTEXT = "recommend:feed"
private const val SONGS_PER_COLUMN = 4
private const val EXIT_MS = 320
private const val EXIT_FADE_MS = 200
private val FeaturedCardSize = 220.dp
private val ColumnGap = 12.dp
private val NextColumnPeek = 40.dp
private val RowEdgePadding = 16.dp
private val TwoColumnMinWidth = 600.dp

/**
 * How wide one quick-pick column is, gap included, in a row of the given width: the columns of a
 * page fill the row except for a peek of the next column. A phone shows one column per page; a
 * wider screen shows two, so the rows do not stretch across a tablet.
 */
fun recommendedColumnWidth(rowWidth: Dp): Dp {
    var columnsPerPage = 1
    if (rowWidth >= TwoColumnMinWidth) {
        columnsPerPage = 2
    }
    val pageWidth = rowWidth - RowEdgePadding - NextColumnPeek
    return pageWidth / columnsPerPage
}

/**
 * "Made for you" as quick-pick columns, each tile with the reason it was picked. A song the user
 * says "less like this" about collapses out of its column; a column left empty closes too, so
 * the others slide over without any song changing columns.
 */
@Composable
fun RecommendedGrid(
    title: String,
    items: List<RecommendedItem>,
    viewModel: HomeViewModel,
    modifier: Modifier = Modifier,
) {
    val playerController = LocalAppContainer.current.playerController
    val isDismissed = rememberIsDismissed()
    var menuItem by remember { mutableStateOf<RecommendedItem?>(null) }
    val tracks = items.map { item -> item.track }
    val columns = items.withIndex().chunked(SONGS_PER_COLUMN)
    val listState = rememberLazyListState()
    Column(modifier = modifier) {
        SectionHeader(title = title)
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val columnWidth = recommendedColumnWidth(maxWidth)
            LazyRow(
                state = listState,
                flingBehavior = rememberSnapFlingBehavior(listState),
                contentPadding = PaddingValues(horizontal = RowEdgePadding),
            ) {
                itemsIndexed(columns, key = { _, column -> column.first().value.track.videoId }) { _, column ->
                    RecommendedColumn(
                        column = column,
                        modifier = Modifier.animateItem(
                            fadeInSpec = tween(EXIT_MS),
                            fadeOutSpec = tween(EXIT_FADE_MS),
                            placementSpec = tween(EXIT_MS, easing = EmphasizedEasing),
                        ),
                        width = columnWidth,
                        isDismissed = isDismissed,
                        onClick = { entry ->
                            viewModel.click(entry.value, entry.index)
                            playerController.playOrToggle(entry.value.track, tracks, entry.index, FEED_CONTEXT)
                        },
                        onLongClick = { entry -> menuItem = entry.value },
                        onVisible = { entry -> viewModel.impress(entry.value, entry.index) },
                    )
                }
            }
        }
    }
    menuItem?.let { item ->
        TrackActionSheet(track = item.track, reason = item.reason.text, onDismiss = { menuItem = null })
    }
}

@Composable
private fun RecommendedColumn(
    column: List<IndexedValue<RecommendedItem>>,
    width: Dp,
    isDismissed: (Track) -> Boolean,
    onClick: (IndexedValue<RecommendedItem>) -> Unit,
    onLongClick: (IndexedValue<RecommendedItem>) -> Unit,
    onVisible: (IndexedValue<RecommendedItem>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isColumnShown = column.any { entry -> !isDismissed(entry.value.track) }
    AnimatedVisibility(
        modifier = modifier,
        visible = isColumnShown,
        exit = shrinkHorizontally(exitSpec()) + fadeOut(tween(EXIT_FADE_MS)),
    ) {
        Column(modifier = Modifier.width(width).padding(end = ColumnGap)) {
            for (entry in column) {
                RecommendedTile(
                    item = entry.value,
                    isShown = !isDismissed(entry.value.track),
                    onClick = { onClick(entry) },
                    onLongClick = { onLongClick(entry) },
                    onVisible = { onVisible(entry) },
                )
            }
        }
    }
}

@Composable
private fun RecommendedTile(
    item: RecommendedItem,
    isShown: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onVisible: () -> Unit,
) {
    LaunchedEffect(item.track.videoId) { onVisible() }
    AnimatedVisibility(
        visible = isShown,
        exit = shrinkVertically(exitSpec()) + fadeOut(tween(EXIT_FADE_MS)),
    ) {
        // A new ranking puts other songs into the same slot: they cross-fade instead of jumping.
        AnimatedContent(
            targetState = item,
            contentKey = { shown -> shown.track.videoId },
            transitionSpec = { fadeIn(tween(EXIT_MS)) togetherWith fadeOut(tween(EXIT_FADE_MS)) },
            label = "recommendedTile",
        ) { shown ->
            SongTile(track = shown.track, onClick = onClick, reason = shown.reason.text, onLongClick = onLongClick)
        }
    }
}

/**
 * A reason row of cards ("Because you listened to X"). The first row is the most personal one,
 * so it gets large cards to break up the page. A card the user says "less like this" about fades
 * out and the others slide over; a row left with nothing disappears.
 */
@Composable
fun RecommendedCardRow(
    row: RecommendedRow,
    viewModel: HomeViewModel,
    isFeatured: Boolean,
    modifier: Modifier = Modifier,
) {
    val playerController = LocalAppContainer.current.playerController
    val unavailableVideoIds by LocalAppContainer.current.unavailableState.videoIds.collectAsStateWithLifecycle()
    val isDismissed = rememberIsDismissed()
    var menuItem by remember { mutableStateOf<RecommendedItem?>(null) }
    val shownItems = row.items.filter { item -> !isDismissed(item.track) }
    if (shownItems.isEmpty()) {
        return
    }
    val tracks = shownItems.map { item -> item.track }
    val context = "recommend:${row.key}"
    ShelfRow(
        title = row.title,
        modifier = modifier,
        titleLeadingContent = glyphFor(row.reason),
    ) {
        itemsIndexed(shownItems, key = { _, item -> item.track.videoId }) { index, item ->
            LaunchedEffect(item.track.videoId) { viewModel.impress(item, index) }
            MediaCard(
                title = item.track.title,
                subtitle = item.track.artistNames,
                thumbnails = item.track.thumbnails,
                size = cardSizeFor(isFeatured),
                isUnavailable = item.track.videoId in unavailableVideoIds,
                modifier = Modifier
                    .moreOfThisPulse(item.track.videoId)
                    .animateItem(
                        fadeOutSpec = tween(EXIT_FADE_MS),
                        placementSpec = tween(EXIT_MS, easing = EmphasizedEasing),
                    ),
                onClick = {
                    viewModel.click(item, index)
                    playerController.playOrToggle(item.track, tracks, index, context)
                },
                onLongClick = { menuItem = item },
            )
        }
    }
    menuItem?.let { item ->
        TrackActionSheet(track = item.track, reason = item.reason.text, onDismiss = { menuItem = null })
    }
}

/** The sun or moon before a "Your evening mix" title and a record before "Deep cuts from"; other rows have none. */
private fun glyphFor(reason: Reason): (@Composable () -> Unit)? {
    val daypart = reason.daypart
    if (daypart != null) {
        return { DaypartGlyph(daypart) }
    }
    if (reason.isDeepCuts) {
        return { DeepCutGlyph() }
    }
    return null
}

private fun cardSizeFor(isFeatured: Boolean): Dp {
    if (isFeatured) {
        return FeaturedCardSize
    }
    return MediaCardSize
}

private fun <T> exitSpec() = tween<T>(EXIT_MS, easing = EmphasizedEasing)
