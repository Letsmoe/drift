package dev.letsmoe.drift.ui.share

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.LyricLine
import dev.letsmoe.drift.share.LineSelection
import dev.letsmoe.drift.share.MAX_SHARE_LINES
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.theme.DriftTheme

internal val LYRIC_PICKER_HEIGHT = 196.dp
private const val SELECTION_FADE_MS = 220

/**
 * The lyrics of the song to choose the card's lines from: tapping a line next to the chosen ones
 * adds it (up to four), tapping an end line takes it off. Without lyrics it says the card shows
 * just the cover.
 */
@Composable
internal fun LyricPicker(
    lyrics: ShareLyrics,
    selection: LineSelection?,
    onToggleLine: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Crossfade(targetState = lyrics, animationSpec = tween(SELECTION_FADE_MS), modifier = modifier, label = "pickerState") { shown ->
        when (shown) {
            ShareLyrics.Loading -> PickerMessage {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = Color.White)
            }
            ShareLyrics.None -> PickerMessage {
                Text(
                    text = "No lyrics for this song, so the card shows the cover, title and artist.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DriftTheme.colors.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 32.dp),
                )
            }
            is ShareLyrics.Ready -> LyricRows(shown.lines, selection, onToggleLine)
        }
    }
}

@Composable
private fun PickerMessage(content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        content()
    }
}

@Composable
private fun LyricRows(lines: List<LyricLine>, selection: LineSelection?, onToggleLine: (Int) -> Unit) {
    val listState = rememberLazyListState()
    LaunchedEffect(lines) {
        if (selection != null) {
            // One line above it stays visible for context.
            listState.scrollToItem((selection.firstIndex - 1).coerceAtLeast(0))
        }
    }
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "Tap lines to put on the card, up to $MAX_SHARE_LINES in a row",
            style = MaterialTheme.typography.labelMedium,
            color = DriftTheme.colors.textDim,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        )
        LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
            itemsIndexed(lines) { index, line ->
                LyricRow(
                    line = line,
                    isSelected = selection != null && selection.contains(index) && line.text.isNotBlank(),
                    onClick = { onToggleLine(index) },
                )
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}

@Composable
private fun LyricRow(line: LyricLine, isSelected: Boolean, onClick: () -> Unit) {
    if (line.text.isBlank()) {
        Spacer(Modifier.height(10.dp))
        return
    }
    val background by animateColorAsState(
        targetValue = rowBackground(isSelected),
        animationSpec = tween(SELECTION_FADE_MS),
        label = "lyricRowBackground",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(14.dp))
            .pressScaleClickable(onClick = onClick)
            .background(background)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = line.text,
            style = MaterialTheme.typography.bodyLarge,
            color = rowTextColor(isSelected),
            modifier = Modifier.weight(1f),
        )
        if (isSelected) {
            Icon(
                DriftIcons.Check.outline,
                contentDescription = "On the card",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun rowBackground(isSelected: Boolean): Color {
    if (isSelected) {
        return MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    }
    return Color.Transparent
}

@Composable
private fun rowTextColor(isSelected: Boolean): Color {
    if (isSelected) {
        return MaterialTheme.colorScheme.onSurface
    }
    return DriftTheme.colors.textMuted
}
