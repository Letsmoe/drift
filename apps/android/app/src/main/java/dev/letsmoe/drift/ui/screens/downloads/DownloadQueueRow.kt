package dev.letsmoe.drift.ui.screens.downloads

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.DownloadItem
import dev.letsmoe.drift.core.model.DownloadState
import dev.letsmoe.drift.core.model.DownloadStatus
import dev.letsmoe.drift.ui.components.Cover
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.theme.DriftTheme

private const val PROGRESS_ANIMATION_MS = 260

/** A download that is waiting, running or failed: its cover, its status and a progress ring that cancels it. */
@Composable
fun DownloadQueueRow(
    item: DownloadItem,
    status: DownloadStatus,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var statusColor = DriftTheme.colors.textDim
    if (status.state == DownloadState.Failed) {
        statusColor = MaterialTheme.colorScheme.error
    }
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Cover(item.track.thumbnails, size = 44.dp)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.track.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = queueStatusText(status),
                style = MaterialTheme.typography.bodySmall,
                color = statusColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (status.state == DownloadState.Failed) {
            RingButton(
                status = status,
                icon = DriftIcons.Download.outline,
                description = "Retry download of ${item.track.title}",
                onClick = onRetry,
                showsProgress = false,
            )
        }
        RingButton(
            status = status,
            icon = DriftIcons.Close.outline,
            description = "Cancel download of ${item.track.title}",
            onClick = onCancel,
            showsProgress = status.state != DownloadState.Failed,
        )
    }
}

/** A round button with the download's progress drawn around it. */
@Composable
private fun RingButton(
    status: DownloadStatus,
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    showsProgress: Boolean = true,
) {
    Box(
        modifier = Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (showsProgress) {
            ProgressRing(status = status)
        }
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = DriftTheme.colors.textMuted,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun ProgressRing(status: DownloadStatus) {
    val animatedFraction by animateFloatAsState(
        targetValue = status.fraction,
        animationSpec = tween(PROGRESS_ANIMATION_MS, easing = LinearEasing),
        label = "ringProgress",
    )
    val ringModifier = Modifier.fillMaxSize().padding(3.dp)
    val isStarting = status.state == DownloadState.Downloading && status.bytesTotal <= 0
    if (isStarting) {
        CircularProgressIndicator(
            modifier = ringModifier,
            strokeWidth = 3.dp,
            trackColor = DriftTheme.colors.surfaceHover,
        )
        return
    }
    CircularProgressIndicator(
        progress = { animatedFraction },
        modifier = ringModifier,
        strokeWidth = 3.dp,
        trackColor = DriftTheme.colors.surfaceHover,
        gapSize = 0.dp,
    )
}
