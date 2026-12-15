package dev.letsmoe.drift.ui.screens.discover

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.Feedback
import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.components.AddToPlaylistButton
import dev.letsmoe.drift.ui.components.LikeButton
import dev.letsmoe.drift.ui.components.pressScale
import dev.letsmoe.drift.ui.icons.DriftIcon
import dev.letsmoe.drift.ui.icons.DriftIcons

private val BubbleSize = 48.dp
private val BubbleShade = Color.Black.copy(alpha = 0.28f)
private val LabelColor = Color.White.copy(alpha = 0.82f)

/**
 * The column beside the song: like, add to a playlist, and the two verdicts for the recommender.
 * Like and the playlist button are the ones the rest of the app uses.
 */
@Composable
fun DiscoverActions(
    track: Track,
    onMoreOfThis: () -> Unit,
    onLessLikeThis: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ActionBubble(label = "Like") {
            LikeButton(track = track, kind = ItemKind.Song, idleTint = Color.White)
        }
        ActionBubble(label = "Playlist") {
            AddToPlaylistButton(track = track, idleTint = Color.White)
        }
        FeedbackBubble(track = track, verdict = Feedback.More, icon = DriftIcons.ThumbsUp, label = "More", onClick = onMoreOfThis)
        FeedbackBubble(track = track, verdict = Feedback.Less, icon = DriftIcons.ThumbsDown, label = "Less", onClick = onLessLikeThis)
    }
}

@Composable
private fun ActionBubble(label: String, content: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(BubbleSize)
                .clip(CircleShape)
                .background(BubbleShade),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = LabelColor)
    }
}

// A verdict already given shows filled and in the accent, like in the track sheet.
@Composable
private fun FeedbackBubble(track: Track, verdict: Feedback, icon: DriftIcon, label: String, onClick: () -> Unit) {
    val feedbackState = LocalAppContainer.current.feedbackState
    val given by feedbackState.given.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    val isGiven = given[track.videoId] == verdict
    val tint by animateColorAsState(
        targetValue = if (isGiven) MaterialTheme.colorScheme.primary else Color.White,
        label = "feedbackBubbleTint",
    )
    val interactionSource = remember { MutableInteractionSource() }
    ActionBubble(label = label) {
        IconButton(
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            },
            interactionSource = interactionSource,
            modifier = Modifier.pressScale(interactionSource),
        ) {
            Icon(imageVector = icon.select(isGiven), contentDescription = feedbackDescription(verdict), tint = tint)
        }
    }
}

private fun feedbackDescription(verdict: Feedback): String {
    if (verdict == Feedback.More) {
        return "More of this"
    }
    return "Less like this"
}

/** Starts the song in full: it joins the queue and Now Playing opens. */
@Composable
fun PlayFullSongButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interactionSource = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier.pressScale(interactionSource),
    ) {
        Icon(imageVector = DriftIcons.Play.filled, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(text = "  Play full song", style = MaterialTheme.typography.labelLarge)
    }
}
