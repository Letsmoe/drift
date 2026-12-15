package dev.letsmoe.drift.ui.screens.importing

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.importing.ImportState
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.theme.DriftTheme

private const val COUNT_GLIDE_MS = 700
private const val LABEL_FADE_MS = 220
private const val FEED_SLIDE_MS = 380
private const val FEED_FADE_STEP = 0.32f
private const val FEED_MIN_ALPHA = 0.25f

internal fun LazyListScope.loadingStep(state: ImportState) {
    item(key = "loading") {
        LoadingView(state)
    }
}

/** A breathing ring in the chosen provider's colours while the source is read. */
@Composable
private fun LoadingView(state: ImportState) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        ImportRing(provider = providerOf(state), fraction = 0f, isIndeterminate = true)
        Text("Reading what is in there", style = MaterialTheme.typography.titleMedium)
        DimText("This only takes a moment.")
    }
}

internal fun LazyListScope.runningStep(state: ImportState, onCancel: () -> Unit) {
    item(key = "running") {
        RunningView(state = state, onCancel = onCancel)
    }
}

@Composable
private fun RunningView(state: ImportState, onCancel: () -> Unit) {
    val progress = state.progress
    val total = progress?.total ?: 0
    val provider = providerOf(state)
    var recent by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(progress?.current) {
        recent = recentItems(recent, progress?.current.orEmpty())
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ImportRing(provider = provider, fraction = state.progressFraction, isIndeterminate = total == 0)
        PhaseLabel(state.phaseLabel)
        if (progress != null && total > 0) {
            CountUp(done = progress.done, total = total, percent = percentLabel(state.progressFraction, isFinished = false))
        }
        RecentFeed(items = recent, provider = provider)
        DimText("You can leave this screen. The import keeps running and shows its progress in a notification.")
        SpringOutlinedButton(onClick = onCancel) { Text("Cancel import") }
    }
}

@Composable
private fun PhaseLabel(label: String) {
    AnimatedContent(
        targetState = label,
        transitionSpec = { fadeIn(tween(LABEL_FADE_MS)) togetherWith fadeOut(tween(LABEL_FADE_MS)) },
        label = "phaseLabel",
    ) { text ->
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

/** The number of handled items counts up as the core reports them, with the share beside it. */
@Composable
private fun CountUp(done: Int, total: Int, percent: String) {
    val shownDone by animateIntAsState(done, tween(COUNT_GLIDE_MS, easing = EmphasizedEasing), label = "countUp")
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(shownDone.toString(), style = MaterialTheme.typography.headlineLarge)
        Text(
            "of $total, $percent",
            style = MaterialTheme.typography.bodyMedium,
            color = DriftTheme.colors.textMuted,
            modifier = Modifier.padding(bottom = 6.dp),
        )
    }
}

/** The last few items, newest on top; each slides in from above while the older ones fade. */
@Composable
private fun RecentFeed(items: List<String>, provider: ImportProvider) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { index, name ->
            key(name) {
                FeedRow(name = name, fadeLevel = index, provider = provider)
            }
        }
    }
}

@Composable
private fun FeedRow(name: String, fadeLevel: Int, provider: ImportProvider) {
    val visibleState = remember { MutableTransitionState(false).apply { targetState = true } }
    val rowAlpha by animateFloatAsState(
        targetValue = (1f - fadeLevel * FEED_FADE_STEP).coerceAtLeast(FEED_MIN_ALPHA),
        animationSpec = tween(FEED_SLIDE_MS),
        label = "feedAlpha",
    )
    val dotColor by animateColorAsState(brandOf(provider).bright, label = "feedDot")
    AnimatedVisibility(
        visibleState = visibleState,
        enter = fadeIn(tween(FEED_SLIDE_MS)) + slideInVertically(tween(FEED_SLIDE_MS, easing = EmphasizedEasing)) { -it },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(rowAlpha)
                .clip(RoundedCornerShape(14.dp))
                .background(DriftTheme.colors.surfaceRaised)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor))
            Text(
                name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
