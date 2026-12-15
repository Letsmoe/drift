package dev.letsmoe.drift.ui.screens.downloads

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Canvas
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.DownloadSummary
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.formatBytes
import dev.letsmoe.drift.ui.formatSongCount
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.theme.DriftTheme

private const val BAR_ANIMATION_MS = 700
private const val COUNT_ANIMATION_MS = 700
private const val PILL_COLOR_MS = 300
private const val PULSE_MS = 900
private const val BYTES_PER_ANIMATED_UNIT = 1024f * 1024f
private const val CARD_TINT_ALPHA = 0.16f
private const val TRACK_ALPHA = 0.08f
private val BarHeight = 10.dp
private val SegmentGap = 3.dp

private val CollectionsColor = Color(0xFF38BDF8)
private val SongsColor = Color(0xFFA78BFA)
private val AmberColor = Color(0xFFFBBF24)

@Composable
private fun segmentColor(kind: StorageSegmentKind): Color {
    return when (kind) {
        StorageSegmentKind.Smart -> MaterialTheme.colorScheme.primary
        StorageSegmentKind.Collections -> CollectionsColor
        StorageSegmentKind.Songs -> SongsColor
    }
}

/** What the downloads take on this device: the total, a segmented bar by kind and the queue's state. */
@Composable
fun StorageHeaderCard(
    breakdown: StorageBreakdown,
    summary: DownloadSummary,
    onTogglePause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(24.dp)
    val tint = MaterialTheme.colorScheme.primary.copy(alpha = CARD_TINT_ALPHA)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(tint, MaterialTheme.colorScheme.surface)))
            .border(1.dp, DriftTheme.colors.border, shape)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        HeaderTopRow(summary = summary, onTogglePause = onTogglePause)
        HeaderTotal(breakdown = breakdown)
        SegmentedStorageBar(breakdown = breakdown)
        StorageLegend(breakdown = breakdown)
        WifiNotice(isVisible = summary.blocked && !summary.paused)
    }
}

@Composable
private fun HeaderTopRow(summary: DownloadSummary, onTogglePause: () -> Unit) {
    val kind = pillKindOf(summary)
    var onClick: (() -> Unit)? = null
    if (pillTogglesPause(kind)) {
        onClick = onTogglePause
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "On this device",
            style = MaterialTheme.typography.labelLarge,
            color = DriftTheme.colors.textMuted,
        )
        DownloadsStatusPill(kind = kind, label = pillLabel(kind, summary), onClick = onClick)
    }
}

@Composable
private fun HeaderTotal(breakdown: StorageBreakdown) {
    val animatedUnits by animateFloatAsState(
        targetValue = breakdown.totalBytes / BYTES_PER_ANIMATED_UNIT,
        animationSpec = tween(COUNT_ANIMATION_MS, easing = EmphasizedEasing),
        label = "totalBytes",
    )
    val shownBytes = (animatedUnits * BYTES_PER_ANIMATED_UNIT).toLong()
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = formatBytes(shownBytes),
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = formatSongCount(breakdown.totalSongs),
            style = MaterialTheme.typography.bodyLarge,
            color = DriftTheme.colors.textMuted,
            modifier = Modifier.padding(bottom = 6.dp),
        )
    }
}

/** One bar in three colours; each segment glides to its share and the bar never recomposes while it moves. */
@Composable
private fun SegmentedStorageBar(breakdown: StorageBreakdown) {
    val animatedFractions = StorageSegmentKind.entries.map { kind ->
        animateFloatAsState(
            targetValue = breakdown.fractionOf(kind),
            animationSpec = tween(BAR_ANIMATION_MS, easing = EmphasizedEasing),
            label = "segment-${kind.name}",
        )
    }
    val colors = StorageSegmentKind.entries.map { kind -> segmentColor(kind) }
    val trackColor = Color.White.copy(alpha = TRACK_ALPHA)
    Canvas(modifier = Modifier.fillMaxWidth().height(BarHeight)) {
        val radius = CornerRadius(size.height / 2)
        drawRoundRect(color = trackColor, cornerRadius = radius)
        val fractions = animatedFractions.map { state -> state.value }
        val spans = segmentSpans(fractions, size.width, SegmentGap.toPx())
        for ((index, span) in spans.withIndex()) {
            if (span.width <= 0f) {
                continue
            }
            drawRoundRect(
                color = colors[index],
                topLeft = Offset(span.start, 0f),
                size = Size(span.width, size.height),
                cornerRadius = radius,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StorageLegend(breakdown: StorageBreakdown) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().animateContentSize(),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (segment in breakdown.segments) {
            LegendEntry(segment = segment)
        }
        if (breakdown.segments.isEmpty()) {
            Text(
                text = "Nothing downloaded yet",
                style = MaterialTheme.typography.bodySmall,
                color = DriftTheme.colors.textDim,
            )
        }
    }
}

@Composable
private fun LegendEntry(segment: StorageSegment) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(segmentColor(segment.kind)))
        Text(text = segment.kind.label, style = MaterialTheme.typography.bodySmall)
        Text(
            text = formatBytes(segment.bytes),
            style = MaterialTheme.typography.bodySmall,
            color = DriftTheme.colors.textDim,
        )
    }
}

@Composable
private fun WifiNotice(isVisible: Boolean) {
    AnimatedVisibility(
        visible = isVisible,
        enter = expandVertically(tween(300, easing = EmphasizedEasing)) + fadeIn(tween(200)),
        exit = shrinkVertically(tween(300, easing = EmphasizedEasing)) + fadeOut(tween(200)),
    ) {
        Text(
            text = "Downloads wait for Wi-Fi. You can change this in Settings.",
            style = MaterialTheme.typography.bodySmall,
            color = DriftTheme.colors.textMuted,
        )
    }
}

/** The queue's state in one pill; a running or paused queue toggles when it is tapped. */
@Composable
fun DownloadsStatusPill(kind: DownloadsPillKind, label: String, onClick: (() -> Unit)?) {
    val contentColor by animateColorAsState(pillContentColor(kind), tween(PILL_COLOR_MS), label = "pillContent")
    val containerColor by animateColorAsState(
        targetValue = pillContentColor(kind).copy(alpha = 0.16f),
        animationSpec = tween(PILL_COLOR_MS),
        label = "pillContainer",
    )
    var clickModifier = Modifier.clip(RoundedCornerShape(percent = 50))
    if (onClick != null) {
        clickModifier = Modifier.pressScaleClickable(onClick = onClick).clip(RoundedCornerShape(percent = 50))
    }
    Row(
        modifier = clickModifier
            .background(containerColor)
            .animateContentSize(tween(300, easing = EmphasizedEasing))
            .padding(start = 10.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Crossfade(targetState = kind, animationSpec = tween(PILL_COLOR_MS), label = "pillIcon") { shownKind ->
            PillLeading(kind = shownKind, color = contentColor)
        }
        AnimatedContent(targetState = label, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(200)) }, label = "pillLabel") { shownLabel ->
            Text(text = shownLabel, style = MaterialTheme.typography.labelLarge, color = contentColor)
        }
    }
}

@Composable
private fun pillContentColor(kind: DownloadsPillKind): Color {
    return when (kind) {
        DownloadsPillKind.Downloading -> MaterialTheme.colorScheme.primary
        DownloadsPillKind.Paused -> AmberColor
        DownloadsPillKind.WaitingForWifi -> AmberColor
        DownloadsPillKind.Failed -> MaterialTheme.colorScheme.error
        DownloadsPillKind.UpToDate -> DriftTheme.colors.textMuted
    }
}

@Composable
private fun PillLeading(kind: DownloadsPillKind, color: Color) {
    if (kind == DownloadsPillKind.Downloading) {
        PulsingDot(color = color)
        return
    }
    val icon = when (kind) {
        DownloadsPillKind.Paused -> DriftIcons.Play.filled
        DownloadsPillKind.WaitingForWifi -> DriftIcons.Clock.outline
        DownloadsPillKind.Failed -> DriftIcons.Warning.outline
        else -> DriftIcons.Check.outline
    }
    Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
}

@Composable
private fun PulsingDot(color: Color) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(PULSE_MS), RepeatMode.Reverse),
        label = "pulseAlpha",
    )
    Box(modifier = Modifier.size(16.dp), contentAlignment = Alignment.Center) {
        Box(modifier = Modifier.size(8.dp).alpha(pulseAlpha).clip(CircleShape).background(color))
    }
}
