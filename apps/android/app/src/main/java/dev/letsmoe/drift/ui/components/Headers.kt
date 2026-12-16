package dev.letsmoe.drift.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.theme.DriftTheme

/**
 * A section title; [onAction] adds a trailing "See all" style link and [leadingContent] a small
 * mark before the title.
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    leadingContent: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        if (leadingContent != null) {
            leadingContent()
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = DriftTheme.colors.textMuted,
                modifier = Modifier
                    .clickable(onClick = onAction)
                    .padding(8.dp),
            )
        }
    }
}

@Composable
fun LoadingState(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = DriftTheme.colors.accent)
    }
}

@Composable
fun ErrorState(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(DriftIcons.Warning.outline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = DriftTheme.colors.textMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 16.dp),
        )
        OutlinedButton(onClick = onRetry) {
            Text("Try again")
        }
    }
}

/** The two pills of [PlayShuffleButtons]. */
enum class PlayShuffleChoice { Play, Shuffle }

private val PillIconSize = 18.dp

/**
 * Apple Music style: a filled Play pill and a tonal Shuffle pill side by side. While the songs
 * are still being read, [busy] names the pill that was pressed: it shows a spinner and both
 * pills ignore taps.
 */
@Composable
fun PlayShuffleButtons(
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
    playLabel: String = "Play",
    shuffleLabel: String = "Shuffle",
    busy: PlayShuffleChoice? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Button(
            onClick = { if (busy == null) onPlay() },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(50),
            contentPadding = ButtonDefaults.ContentPadding,
        ) {
            if (busy == PlayShuffleChoice.Play) {
                PillSpinner()
            } else {
                Icon(DriftIcons.Play.filled, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
            }
            Text(playLabel, style = MaterialTheme.typography.labelLarge)
        }
        FilledTonalButton(
            onClick = { if (busy == null) onShuffle() },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(50),
        ) {
            if (busy == PlayShuffleChoice.Shuffle) {
                PillSpinner()
            } else {
                Icon(DriftIcons.Shuffle.outline, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
            }
            Text(shuffleLabel, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun PillSpinner() {
    CircularProgressIndicator(
        modifier = Modifier.padding(end = 8.dp).size(PillIconSize),
        strokeWidth = 2.dp,
        color = LocalContentColor.current,
    )
}
