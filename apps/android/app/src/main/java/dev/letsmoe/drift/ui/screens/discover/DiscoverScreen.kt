package dev.letsmoe.drift.ui.screens.discover

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.DiscoverItem
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.LocalOpenNowPlaying
import dev.letsmoe.drift.ui.appViewModel
import dev.letsmoe.drift.ui.components.SteerAction
import dev.letsmoe.drift.ui.components.SteerSheet
import dev.letsmoe.drift.ui.screens.common.LoadState
import dev.letsmoe.drift.ui.components.ErrorState
import dev.letsmoe.drift.ui.components.LoadingState
import dev.letsmoe.drift.ui.theme.DriftTheme

// Settles quickly with a little give, like a thumb flick: stiff enough to feel snappy.
private const val SNAP_DAMPING = 0.82f
private const val OFFSCREEN_PAGES = 1

/**
 * Discover: a full-screen vertical feed that plays the catchiest part of songs the user has not
 * heard yet. Swiping up moves on; what was heard before the swipe teaches the recommendations.
 */
@Composable
fun DiscoverScreen(modifier: Modifier = Modifier) {
    val viewModel = appViewModel { container ->
        DiscoverViewModel(
            core = container.core,
            previewPlayer = container.previewPlayer,
            playerController = container.playerController,
            feedbackState = container.feedbackState,
            steeringState = container.steeringState,
            applicationScope = container.applicationScope,
        )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    var showSteer by remember { mutableStateOf(false) }

    DisposableEffect(viewModel) {
        viewModel.enter()
        onDispose { viewModel.leave() }
    }
    LifecycleResumeEffect(viewModel) {
        viewModel.resumeAfterBackground()
        onPauseOrDispose { viewModel.pauseForBackground() }
    }

    Box(modifier = modifier.fillMaxSize()) {
        when (val loaded = state) {
            LoadState.Loading -> LoadingState()
            is LoadState.Error -> ErrorState(message = loaded.message, onRetry = viewModel::retry)
            is LoadState.Content -> FeedContent(viewModel = viewModel, items = loaded.data, session = session)
        }
        DiscoverHeader(onSteer = { showSteer = true }, modifier = Modifier.align(Alignment.TopCenter))
    }
    if (showSteer) {
        SteerSheet(onDismiss = { showSteer = false })
    }
}

@Composable
private fun DiscoverHeader(onSteer: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "Discover",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
        SteerAction(onClick = onSteer)
    }
}

@Composable
private fun FeedContent(viewModel: DiscoverViewModel, items: List<DiscoverItem>, session: Int) {
    if (items.isEmpty()) {
        EmptyFeed(onRetry = viewModel::retry)
        return
    }
    // A new session (after steering) starts at the first page again.
    key(session) {
        FeedPager(viewModel = viewModel, items = items)
    }
}

@Composable
private fun FeedPager(viewModel: DiscoverViewModel, items: List<DiscoverItem>) {
    val pagerState = rememberPagerState(pageCount = { items.size })
    val playback = viewModel.playback.collectAsStateWithLifecycle()
    val openNowPlaying = LocalOpenNowPlaying.current
    val library = LocalAppContainer.current.libraryState

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page -> viewModel.onPageSettled(page) }
    }
    LaunchedEffect(pagerState, viewModel) {
        viewModel.advanceRequests.collect { advanceOnePage(pagerState) }
    }

    VerticalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize(),
        beyondViewportPageCount = OFFSCREEN_PAGES,
        flingBehavior = PagerDefaults.flingBehavior(
            state = pagerState,
            snapAnimationSpec = spring(dampingRatio = SNAP_DAMPING, stiffness = Spring.StiffnessMediumLow),
        ),
        key = { page -> items[page].track.videoId },
    ) { page ->
        val discoverItem = items[page]
        val track = discoverItem.track
        DiscoverPage(
            discoverItem = discoverItem,
            isActive = page == pagerState.settledPage,
            pageOffset = { pagerState.currentPage - page + pagerState.currentPageOffsetFraction },
            playback = playback,
            actions = DiscoverPageActions(
                onTogglePlayback = viewModel::togglePlayback,
                onDoubleTapLike = {
                    if (!library.isLiked(track.videoId)) {
                        library.toggleLike(track)
                    }
                },
                onMoreOfThis = { viewModel.moreOfThis(track) },
                onLessLikeThis = { viewModel.lessLikeThis(track) },
                onPlayFullSong = {
                    viewModel.playFullSong(track)
                    openNowPlaying()
                },
            ),
        )
    }
}

private suspend fun advanceOnePage(pagerState: PagerState) {
    val nextPage = pagerState.currentPage + 1
    if (nextPage >= pagerState.pageCount) {
        return
    }
    pagerState.animateScrollToPage(
        page = nextPage,
        animationSpec = spring(dampingRatio = SNAP_DAMPING, stiffness = Spring.StiffnessMediumLow),
    )
}

@Composable
private fun EmptyFeed(onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "You have heard everything for now",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "Listen to a few songs, or steer the feed towards something new, and come back.",
            style = MaterialTheme.typography.bodyMedium,
            color = DriftTheme.colors.textMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
        )
        TextButton(onClick = onRetry) { Text("Check again") }
    }
}
