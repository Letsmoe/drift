package dev.letsmoe.drift.ui.screens.era

import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.era.centerFraction
import dev.letsmoe.drift.era.nearestItemIndex
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

private val CardGap = 4.dp

/**
 * The decades as a row of big cards that snap to the middle; whichever card rests there is the
 * chosen one and is reported through [onDecadeCentered]. Tapping a card slides it to the middle.
 */
@Composable
fun EraDecadeRow(
    decades: List<Int>,
    initialDecade: Int,
    playingDecade: Int?,
    startingDecade: Int?,
    onDecadeCentered: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rowState = rememberLazyListState(initialFirstVisibleItemIndex = decades.indexOf(initialDecade).coerceAtLeast(0))
    val scope = rememberCoroutineScope()
    val sidePadding = (LocalConfiguration.current.screenWidthDp.dp - EraCardWidth) / 2
    val stridePixels = with(LocalDensity.current) { (EraCardWidth + CardGap).toPx() }.toInt()
    ReportCenteredDecade(rowState, decades, onDecadeCentered)
    LazyRow(
        state = rowState,
        modifier = modifier,
        flingBehavior = rememberSnapFlingBehavior(rowState),
        contentPadding = PaddingValues(horizontal = sidePadding.coerceAtLeast(0.dp)),
        horizontalArrangement = Arrangement.spacedBy(CardGap),
    ) {
        itemsIndexed(decades, key = { _, decade -> decade }) { index, decade ->
            EraDecadeCard(
                decade = decade,
                centeredness = { rowState.centeredness(index, stridePixels) },
                isPlaying = decade == playingDecade,
                isStarting = decade == startingDecade,
                onClick = { scope.launch { rowState.animateScrollToItem(index) } },
            )
        }
    }
}

/** Tells the page which decade is in the middle, with a light tick each time it changes. */
@Composable
private fun ReportCenteredDecade(rowState: LazyListState, decades: List<Int>, onDecadeCentered: (Int) -> Unit) {
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(rowState, decades) {
        var hasReported = false
        snapshotFlow { rowState.centeredIndex() }.filterNotNull().distinctUntilChanged().collect { index ->
            if (hasReported) {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            }
            hasReported = true
            onDecadeCentered(decades[index])
        }
    }
}

private fun LazyListState.centeredIndex(): Int? {
    val info = layoutInfo
    val items = info.visibleItemsInfo
    val centers = items.map { item -> item.offset + item.size / 2 }
    val position = nearestItemIndex(centers, info.viewportSize.width / 2) ?: return null
    return items[position].index
}

private fun LazyListState.centeredness(index: Int, stridePixels: Int): Float {
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { visible -> visible.index == index } ?: return 0f
    return centerFraction(item.offset + item.size / 2, info.viewportSize.width / 2, stridePixels)
}
