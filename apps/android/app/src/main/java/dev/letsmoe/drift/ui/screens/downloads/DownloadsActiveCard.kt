package dev.letsmoe.drift.ui.screens.downloads

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.DownloadStatus
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.theme.DriftTheme

/** How long a finished row takes to slide out before the screen forgets it. */
const val QUEUE_EXIT_MILLIS = 360L

private const val ROW_ANIMATION_MS = 320
private const val ROW_FADE_MS = 220

/** The running queue as a card; rows slide in as downloads are queued and out as they finish. */
@Composable
fun ActiveDownloadsCard(
    shown: List<RetainedQueueItem>,
    statusOf: (RetainedQueueItem) -> DownloadStatus,
    onCancel: (String) -> Unit,
    onRetry: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(20.dp)
    val waitingCount = shown.count { retained -> !retained.isLeaving }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, DriftTheme.colors.border, shape)
            .animateContentSize(tween(ROW_ANIMATION_MS, easing = EmphasizedEasing))
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(text = queueHeadline(waitingCount), style = MaterialTheme.typography.titleSmall)
        for (retained in shown.take(MAX_QUEUE_ROWS)) {
            key(retained.item.track.videoId) {
                QueueRowSlot(retained = retained, status = statusOf(retained), onCancel = onCancel, onRetry = onRetry)
            }
        }
        MoreQueuedNote(hiddenCount = hiddenQueueCount(shown))
    }
}

@Composable
private fun QueueRowSlot(
    retained: RetainedQueueItem,
    status: DownloadStatus,
    onCancel: (String) -> Unit,
    onRetry: (String) -> Unit,
) {
    val visibleState = remember { MutableTransitionState(false) }
    visibleState.targetState = !retained.isLeaving
    val videoId = retained.item.track.videoId
    AnimatedVisibility(
        visibleState = visibleState,
        enter = expandVertically(tween(ROW_ANIMATION_MS, easing = EmphasizedEasing)) + fadeIn(tween(ROW_FADE_MS)),
        exit = shrinkVertically(tween(ROW_ANIMATION_MS, easing = EmphasizedEasing)) + fadeOut(tween(ROW_FADE_MS)),
    ) {
        DownloadQueueRow(
            item = retained.item,
            status = status,
            onCancel = { onCancel(videoId) },
            onRetry = { onRetry(videoId) },
        )
    }
}

@Composable
private fun MoreQueuedNote(hiddenCount: Int) {
    if (hiddenCount <= 0) {
        return
    }
    Text(
        text = "and $hiddenCount more waiting",
        style = MaterialTheme.typography.bodySmall,
        color = DriftTheme.colors.textDim,
        modifier = Modifier.padding(top = 6.dp),
    )
}
