package dev.letsmoe.drift.ui.screens.recap

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.Recap
import dev.letsmoe.drift.core.model.RecapPeriod
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.theme.DriftTheme
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs

private const val BAR_WIDTH_SHARE = 0.62f
private const val IDLE_BAR_ALPHA = 0.45f
private const val EMPTY_BAR_ALPHA = 0.1f
private const val FUTURE_BAR_ALPHA = 0.04f
private const val REVEAL_DELAY_MS = 300
private const val REVEAL_DURATION_MS = 1100
private const val CAPTION_FADE_MS = 160
private const val NO_SELECTION_POSITION = -10f
private val CHART_HEIGHT = 140.dp
private val EMPTY_BAR_HEIGHT = 4.dp

/** The chart's card: a heading, the selected bar's caption, the bars and what they stand for. */
@Composable
fun ListeningChartCard(recap: Recap, period: RecapPeriod, accent: Color, modifier: Modifier = Modifier) {
    val locale = remember { Locale.getDefault() }
    val buckets = remember(recap) {
        buildChartBuckets(
            period = period,
            since = recapLocalDate(recap.since),
            untilExclusive = recapLocalDate(recap.until),
            days = recap.days,
            today = LocalDate.now(ZoneId.systemDefault()),
            locale = locale,
        )
    }
    var heading = "Listening per day"
    if (period == RecapPeriod.Year) {
        heading = "Listening per month"
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(20.dp))
            .padding(16.dp),
    ) {
        Text(text = heading, style = MaterialTheme.typography.titleMedium)
        ListeningChart(buckets = buckets, accent = accent, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun ListeningChart(buckets: List<ChartBucket>, accent: Color, modifier: Modifier = Modifier) {
    val fractions = remember(buckets) { barFractions(buckets) }
    var selectedIndex by remember(buckets) { mutableStateOf(peakBucketIndex(buckets)) }
    val reveal = remember(buckets) { Animatable(0f) }
    LaunchedEffect(buckets) {
        reveal.animateTo(1f, tween(REVEAL_DURATION_MS, delayMillis = REVEAL_DELAY_MS, easing = LinearEasing))
    }
    var selectionTarget = NO_SELECTION_POSITION
    val selected = selectedIndex
    if (selected != null) {
        selectionTarget = selected.toFloat()
    }
    val selectionPosition = animateFloatAsState(
        targetValue = selectionTarget,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "chartSelection",
    )

    Column(modifier = modifier) {
        SelectedCaption(buckets = buckets, selectedIndex = selected)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(CHART_HEIGHT)
                .pointerInput(buckets) {
                    detectTapGestures { tap ->
                        selectedIndex = bucketIndexAt(tap.x, size.width.toFloat(), buckets.size)
                    }
                },
        ) {
            drawBars(
                buckets = buckets,
                fractions = fractions,
                accent = accent,
                reveal = reveal.value,
                selectionPosition = selectionPosition.value,
            )
        }
        BucketLabels(buckets = buckets)
    }
}

@Composable
private fun SelectedCaption(buckets: List<ChartBucket>, selectedIndex: Int?) {
    var caption = "No listening yet"
    if (selectedIndex != null) {
        caption = chartCaption(buckets[selectedIndex])
    }
    AnimatedContent(
        targetState = caption,
        transitionSpec = { fadeIn(tween(CAPTION_FADE_MS)) togetherWith fadeOut(tween(CAPTION_FADE_MS)) },
        label = "chartCaption",
        modifier = Modifier.padding(bottom = 12.dp),
    ) { text ->
        Text(text = text, style = MaterialTheme.typography.bodySmall, color = DriftTheme.colors.textMuted)
    }
}

private fun DrawScope.drawBars(
    buckets: List<ChartBucket>,
    fractions: List<Float>,
    accent: Color,
    reveal: Float,
    selectionPosition: Float,
) {
    val slotWidth = size.width / buckets.size
    val barWidth = slotWidth * BAR_WIDTH_SHARE
    val emptyHeight = EMPTY_BAR_HEIGHT.toPx()
    buckets.forEachIndexed { index, bucket ->
        val grown = EmphasizedEasing.transform(barRevealProgress(reveal, index, buckets.size))
        val barHeight = emptyHeight + (size.height - emptyHeight) * fractions[index] * grown
        val emphasis = (1f - abs(index - selectionPosition)).coerceIn(0f, 1f)
        drawRoundRect(
            color = barColor(bucket, accent, emphasis),
            topLeft = Offset(index * slotWidth + (slotWidth - barWidth) / 2f, size.height - barHeight),
            size = Size(barWidth, barHeight),
            cornerRadius = CornerRadius(barWidth / 2f),
        )
    }
}

private fun barColor(bucket: ChartBucket, accent: Color, emphasis: Float): Color {
    if (bucket.isFuture) {
        return Color.White.copy(alpha = FUTURE_BAR_ALPHA)
    }
    if (bucket.seconds <= 0) {
        return Color.White.copy(alpha = EMPTY_BAR_ALPHA)
    }
    val alpha = IDLE_BAR_ALPHA + (1f - IDLE_BAR_ALPHA) * emphasis
    return accent.copy(alpha = alpha)
}

@Composable
private fun BucketLabels(buckets: List<ChartBucket>) {
    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        for (bucket in buckets) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    text = bucket.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = DriftTheme.colors.textDim,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.wrapContentWidth(unbounded = true),
                )
            }
        }
    }
}
