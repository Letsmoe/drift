package dev.letsmoe.drift.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.NewRelease
import dev.letsmoe.drift.core.model.RecommendedItem
import dev.letsmoe.drift.releases.HomeRowPlacement
import dev.letsmoe.drift.releases.homeRowPlacement
import dev.letsmoe.drift.releases.homeRowReleases
import dev.letsmoe.drift.ui.screens.releases.NewReleasesRow
import dev.letsmoe.drift.core.model.RecommendedRow
import dev.letsmoe.drift.core.model.Shelf
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.LocalBottomOverlayPadding
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.navigation.openSearch
import dev.letsmoe.drift.ui.appViewModel
import dev.letsmoe.drift.ui.components.Cover
import dev.letsmoe.drift.ui.components.DriftPullToRefresh
import dev.letsmoe.drift.ui.components.ErrorState
import dev.letsmoe.drift.ui.components.LoadingMoreFooter
import dev.letsmoe.drift.ui.components.OnNearEnd
import dev.letsmoe.drift.ui.components.SearchAction
import dev.letsmoe.drift.ui.components.SectionHeader
import dev.letsmoe.drift.ui.components.ShelfRow
import dev.letsmoe.drift.ui.components.Skeleton
import dev.letsmoe.drift.ui.components.SongGrid
import dev.letsmoe.drift.ui.components.SteerAction
import dev.letsmoe.drift.ui.components.SteerSheet
import dev.letsmoe.drift.ui.components.rememberItemOpener
import dev.letsmoe.drift.ui.screens.common.LoadState
import dev.letsmoe.drift.ui.theme.DriftTheme

private const val HOME_CONTEXT = "home"
private const val RECENT_CONTEXT = "home:recent"
private const val RECENT_COLUMNS = 2
private val RecentTileHeight = 56.dp
private val RecentTileShape = RoundedCornerShape(8.dp)

/**
 * Home, top to bottom: a grid of recently played songs, "Made for you" as quick-pick columns,
 * the first reason row as large cards and the others as regular ones, then YouTube's shelves
 * without the songs already shown. No greeting: the page starts with music.
 */
@Composable
fun HomeScreen(modifier: Modifier = Modifier) {
    val viewModel = appViewModel { container ->
        HomeViewModel(container.core, container.impressionLogger, container.steeringState)
    }
    val feed by viewModel.feed.collectAsStateWithLifecycle()
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val recentTracks by viewModel.recentTracks.collectAsStateWithLifecycle()
    val shelvesState by viewModel.shelvesState.collectAsStateWithLifecycle()
    val shelves by viewModel.shelfPager.entries.collectAsStateWithLifecycle()
    val hasMoreShelves by viewModel.shelfPager.hasMore.collectAsStateWithLifecycle()
    val isLoadingMoreShelves by viewModel.shelfPager.isLoadingMore.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val newReleases by LocalAppContainer.current.releasesState.releases.collectAsStateWithLifecycle()
    val newReleasesRow = remember(newReleases) { homeRowReleases(newReleases) }
    val newReleasesPlacement = homeRowPlacement(newReleases)
    val listState = rememberLazyListState()
    var showSteer by remember { mutableStateOf(false) }
    val navController = LocalNavController.current
    val launchpad = rememberLaunchpad(viewModel, listState)
    listState.OnNearEnd(isEnabled = hasMoreShelves, onNearEnd = viewModel.shelfPager::loadMore)
    val shownVideoIds = remember(recentTracks, feed) { shownVideoIdsOf(recentTracks, feed) }
    val homeShelves = remember(shelves, shownVideoIds) { shelves.forHome(shownVideoIds) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                SteerAction(onClick = { showSteer = true })
                SearchAction(onClick = { navController.openSearch() })
            }
            DriftPullToRefresh(isRefreshing = isRefreshing, onRefresh = viewModel::refresh) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 4.dp, bottom = LocalBottomOverlayPadding.current),
                    verticalArrangement = Arrangement.spacedBy(28.dp),
                ) {
                    if (recentTracks.size >= RECENT_COLUMNS) {
                        item(key = "recent") { Box(modifier = Modifier.animateItem()) { RecentGrid(recentTracks) } }
                    }
                    launchpadItems(launchpad)
                    if (newReleasesPlacement == HomeRowPlacement.Top) {
                        newReleasesItem(newReleasesRow)
                    }
                    recommendationSections(viewModel, feed, rows)
                    if (newReleasesPlacement == HomeRowPlacement.Lower) {
                        newReleasesItem(newReleasesRow)
                    }
                    shelfSections(viewModel, shelvesState, homeShelves)
                    if (isLoadingMoreShelves) {
                        item { LoadingMoreFooter() }
                    }
                }
            }
        }
        HomeCoachMarks(launchpad)
    }
    if (showSteer) {
        SteerSheet(onDismiss = { showSteer = false })
    }
    MoodPromptHost(launchpad)
}

private fun LazyListScope.newReleasesItem(releases: List<NewRelease>) {
    if (releases.isEmpty()) {
        return
    }
    item(key = "new-releases") {
        NewReleasesRow(releases = releases, modifier = Modifier.animateItem())
    }
}

private fun shownVideoIdsOf(recentTracks: List<Track>, feed: LoadState<List<RecommendedItem>>): Set<String> {
    val videoIds = recentTracks.map { track -> track.videoId }.toMutableSet()
    if (feed is LoadState.Content) {
        videoIds.addAll(feed.data.map { item -> item.track.videoId })
    }
    return videoIds
}

/** Recently played songs as two columns of compact tiles, the way back into what was on. */
@Composable
private fun RecentGrid(tracks: List<Track>) {
    val playerController = LocalAppContainer.current.playerController
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tracks.chunked(RECENT_COLUMNS).forEachIndexed { rowIndex, rowTracks ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowTracks.forEachIndexed { columnIndex, track ->
                    val index = rowIndex * RECENT_COLUMNS + columnIndex
                    RecentTile(
                        track = track,
                        onClick = { playerController.playOrToggle(track, tracks, index, RECENT_CONTEXT) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentTile(track: Track, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .height(RecentTileHeight)
            .clip(RecentTileShape)
            .background(Color.White.copy(alpha = 0.08f))
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Cover(thumbnails = track.thumbnails, size = RecentTileHeight, shape = RoundedCornerShape(0.dp))
        Text(
            text = track.title,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
        )
    }
}

private fun LazyListScope.recommendationSections(
    viewModel: HomeViewModel,
    feed: LoadState<List<RecommendedItem>>,
    rows: LoadState<List<RecommendedRow>>,
) {
    when (feed) {
        LoadState.Loading -> item(key = "feed-loading") { SongGridSkeleton(title = "Made for you") }
        is LoadState.Error -> item(key = "feed-error") { SectionNote("Recommendations are unavailable: ${feed.message}") }
        is LoadState.Content -> if (feed.data.isNotEmpty()) {
            item(key = "feed") {
                RecommendedGrid(
                    title = "Made for you",
                    items = feed.data,
                    viewModel = viewModel,
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
    when (rows) {
        LoadState.Loading -> item(key = "rows-loading") { CardRowSkeleton() }
        is LoadState.Error -> Unit
        is LoadState.Content -> rows.data.forEachIndexed { index, row ->
            item(key = "row-${row.key}") {
                RecommendedCardRow(
                    row = row,
                    viewModel = viewModel,
                    isFeatured = index == 0,
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

private fun LazyListScope.shelfSections(
    viewModel: HomeViewModel,
    shelvesState: LoadState<Unit>,
    shelves: List<Shelf>,
) {
    when (shelvesState) {
        LoadState.Loading -> {
            item(key = "shelves-loading") { SongGridSkeleton(title = "") }
            item(key = "shelves-loading-cards") { CardRowSkeleton() }
        }
        is LoadState.Error -> item(key = "shelves-error") {
            Box(modifier = Modifier.fillMaxWidth().height(280.dp)) {
                ErrorState(message = shelvesState.message, onRetry = viewModel::retryShelves)
            }
        }
        is LoadState.Content -> shelves.forEachIndexed { index, shelf ->
            item(key = "shelf-$index-${shelf.title}") {
                Box(modifier = Modifier.animateItem()) { HomeShelf(shelf) }
            }
        }
    }
}

@Composable
private fun HomeShelf(shelf: Shelf) {
    val playerController = LocalAppContainer.current.playerController
    val tracks = shelf.songTracks()
    if (tracks == null) {
        ShelfRow(shelf = shelf, onItemClick = rememberItemOpener(HOME_CONTEXT))
        return
    }
    Column {
        SectionHeader(title = shelf.title)
        SongGrid(
            tracks = tracks,
            onSongClick = { index, track -> playerController.playOrToggle(track, tracks, index, HOME_CONTEXT) },
        )
    }
}

@Composable
private fun SectionNote(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = DriftTheme.colors.textDim,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
    )
}

@Composable
private fun SongGridSkeleton(title: String) {
    Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (title.isNotEmpty()) {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
        }
        repeat(4) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Skeleton(modifier = Modifier.size(52.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Skeleton(modifier = Modifier.fillMaxWidth(0.6f).height(14.dp))
                    Skeleton(modifier = Modifier.fillMaxWidth(0.35f).height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun CardRowSkeleton() {
    Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Skeleton(modifier = Modifier.fillMaxWidth(0.4f).height(22.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), userScrollEnabled = false) {
            itemsIndexed(listOf(0, 1, 2)) { _, _ ->
                Skeleton(modifier = Modifier.size(160.dp))
            }
        }
    }
}
