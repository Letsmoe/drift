package dev.letsmoe.drift.ui.screens.hole

import android.widget.Toast
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.Hole
import dev.letsmoe.drift.hole.firstUnrevealedStep
import dev.letsmoe.drift.hole.isHoleQueue
import dev.letsmoe.drift.hole.isLinePassed
import dev.letsmoe.drift.hole.revealDelayMillis
import dev.letsmoe.drift.hole.stepIndexOf
import dev.letsmoe.drift.hole.stepKey
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.appViewModel
import dev.letsmoe.drift.ui.components.OnNearEnd
import dev.letsmoe.drift.ui.components.RoundPlayButton
import dev.letsmoe.drift.ui.navigation.openArtist
import dev.letsmoe.drift.ui.screens.detail.DetailLoadState
import dev.letsmoe.drift.ui.screens.detail.DetailScaffold
import dev.letsmoe.drift.ui.screens.detail.detailListPadding
import dev.letsmoe.drift.ui.theme.DriftTheme

// One item above the steps: the header.
private const val HEADER_ITEM_COUNT = 1
private val FollowLead = 150.dp
private val FooterHeight = 64.dp

@Composable
fun RabbitHoleScreen(artistId: String, modifier: Modifier = Modifier) {
    val viewModel = appViewModel(key = artistId) { container ->
        RabbitHoleViewModel(container.core, container.playerController, artistId)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message -> Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }
    }
    DetailLoadState(state = state, onRetry = viewModel::retry, modifier = modifier) { hole ->
        RabbitHoleContent(hole = hole, viewModel = viewModel, modifier = modifier)
    }
}

@Composable
private fun RabbitHoleContent(hole: Hole, viewModel: RabbitHoleViewModel, modifier: Modifier) {
    val listState = rememberLazyListState()
    val player = LocalAppContainer.current.playerController
    val queue by player.queue.collectAsStateWithLifecycle()
    val currentTrack by player.currentTrack.collectAsStateWithLifecycle()
    val isPlaying by player.isPlaying.collectAsStateWithLifecycle()
    val isExtending by viewModel.isExtending.collectAsStateWithLifecycle()
    val switchingStep by viewModel.switchingStep.collectAsStateWithLifecycle()

    val isHoleQueue = isHoleQueue(queue.context, hole)
    var currentStep = -1
    if (isHoleQueue) {
        currentStep = stepIndexOf(hole, currentTrack?.videoId)
    }
    FollowPlayback(listState = listState, currentStep = currentStep)
    listState.OnNearEnd(isEnabled = !hole.ended && !isExtending && switchingStep == null, bufferItems = 3) {
        viewModel.extend()
    }

    DetailScaffold(title = "Rabbit hole", listState = listState, modifier = modifier, titleScrollThreshold = 80.dp) {
        HoleList(
            hole = hole,
            listState = listState,
            currentStep = currentStep,
            playingVideoId = currentTrack?.videoId,
            isExtending = isExtending,
            switchingStep = switchingStep,
            header = {
                HoleHeader(
                    hole = hole,
                    isPlaying = isHoleQueue && isPlaying,
                    onPlay = { viewModel.play(0) },
                )
            },
            onPlayTrack = viewModel::playTrack,
            onChoose = viewModel::choose,
        )
    }
}

/** Scrolls the current artist into view when playback moves on, unless the user is dragging the list. */
@Composable
private fun FollowPlayback(listState: LazyListState, currentStep: Int) {
    val leadPixels = with(LocalDensity.current) { FollowLead.roundToPx() }
    LaunchedEffect(currentStep) {
        if (currentStep < 0 || listState.isScrollInProgress) {
            return@LaunchedEffect
        }
        listState.animateScrollToItem(index = currentStep + HEADER_ITEM_COUNT, scrollOffset = -leadPixels)
    }
}

@Composable
private fun HoleList(
    hole: Hole,
    listState: LazyListState,
    currentStep: Int,
    playingVideoId: String?,
    isExtending: Boolean,
    switchingStep: Int?,
    header: @Composable () -> Unit,
    onPlayTrack: (stepIndex: Int, trackIndex: Int) -> Unit,
    onChoose: (stepIndex: Int, candidateIndex: Int) -> Unit,
) {
    val navController = LocalNavController.current
    // Nodes that already grew in stay as they are when the list scrolls them back into view.
    val revealedKeys = remember { mutableSetOf<String>() }
    val firstUnrevealed = firstUnrevealedStep(hole, revealedKeys)

    LazyColumn(state = listState, contentPadding = detailListPadding()) {
        item(key = "header") { header() }
        itemsIndexed(hole.steps, key = { index, step -> stepKey(index, step) }) { index, step ->
            val key = stepKey(index, step)
            val isLast = index == hole.steps.lastIndex
            val nodeState = NodeState(
                isFirst = index == 0,
                hasLineBelow = !isLast || !hole.ended,
                isCurrent = index == currentStep,
                isLineAbovePassed = isLinePassed(index, currentStep),
                isLineBelowPassed = isLinePassed(index + 1, currentStep),
                isDimmed = switchingStep != null && index > switchingStep,
                isSwitching = switchingStep != null,
                playingVideoId = playingVideoId,
                previousArtistName = hole.steps.getOrNull(index - 1)?.artist?.title.orEmpty(),
            )
            HoleNode(
                step = step,
                state = nodeState,
                alreadyRevealed = key in revealedKeys,
                revealDelayMillis = revealDelayMillis(index, firstUnrevealed),
                onRevealed = { revealedKeys.add(key) },
                onOpenArtist = { navController.openArtist(step.artist.id) },
                onPlayTrack = { trackIndex -> onPlayTrack(index, trackIndex) },
                onChoose = { choice -> onChoose(index, choice.candidateIndex) },
                modifier = Modifier.animateItem(),
            )
        }
        item(key = "footer") { HoleFooter(hole = hole, isExtending = isExtending) }
    }
}

@Composable
private fun HoleHeader(hole: Hole, isPlaying: Boolean, onPlay: () -> Unit) {
    val seedName = hole.steps.firstOrNull()?.artist?.title.orEmpty()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 64.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = "Rabbit hole", style = MaterialTheme.typography.headlineMedium)
            Text(
                text = "From $seedName, ${hole.steps.size} artists deep",
                style = MaterialTheme.typography.bodyMedium,
                color = DriftTheme.colors.textMuted,
                maxLines = 2,
            )
        }
        RoundPlayButton(isPlaying = isPlaying, onClick = onPlay, contentDescription = "Play the whole rabbit hole")
    }
}

/** The end of the rail: a pulsing dot while more steps load, a short note once there are none. */
@Composable
private fun HoleFooter(hole: Hole, isExtending: Boolean) {
    val idleColor = DriftTheme.colors.borderStrong
    val dotColor = MaterialTheme.colorScheme.primary
    val pulse by rememberInfiniteTransition(label = "holeFooter").animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "holeFooterPulse",
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(FooterHeight)
            .drawBehind {
                if (hole.ended) {
                    return@drawBehind
                }
                val x = RailCenterX.toPx()
                val centerY = size.height / 2
                drawLine(idleColor, Offset(x, 0f), Offset(x, centerY), 3.dp.toPx(), StrokeCap.Round)
                if (isExtending) {
                    drawCircle(dotColor.copy(alpha = pulse), radius = 6.dp.toPx() * pulse, center = Offset(x, centerY))
                    return@drawBehind
                }
                drawCircle(idleColor, radius = 4.dp.toPx(), center = Offset(x, centerY))
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        if (hole.ended) {
            Text(
                text = "That is as deep as it goes",
                style = MaterialTheme.typography.labelMedium,
                color = DriftTheme.colors.textDim,
                modifier = Modifier.padding(start = 16.dp),
            )
        }
    }
}
