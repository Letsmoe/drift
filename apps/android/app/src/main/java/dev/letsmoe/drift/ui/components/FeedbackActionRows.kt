package dev.letsmoe.drift.ui.components

import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.Feedback
import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.icons.DriftIcons

private const val PULSE_SCALE = 1.06f
private const val PULSE_UP_MS = 110

/**
 * The two recommendation rows of a track's sheet. A verdict already given shows filled and in the
 * accent; choosing it again repeats it, which for "less" makes it stick for good.
 */
@Composable
fun FeedbackActionRows(track: Track, kind: ItemKind, dismiss: () -> Unit) {
    val feedbackState = LocalAppContainer.current.feedbackState
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val given by feedbackState.given.collectAsStateWithLifecycle()
    LaunchedEffect(track.videoId) { feedbackState.ensure(listOf(track.videoId)) }
    val verdict = given[track.videoId]

    ActionRow(
        icon = DriftIcons.ThumbsUp,
        label = "More of this",
        isActive = verdict == Feedback.More,
        tint = feedbackTint(isActive = verdict == Feedback.More),
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            feedbackState.give(track, Feedback.More, kind)
            Toast.makeText(context, "You'll get more like this", Toast.LENGTH_SHORT).show()
            dismiss()
        },
    )
    ActionRow(
        icon = DriftIcons.ThumbsDown,
        label = "Less like this",
        isActive = verdict == Feedback.Less,
        tint = feedbackTint(isActive = verdict == Feedback.Less),
        onClick = {
            feedbackState.give(track, Feedback.Less, kind)
            Toast.makeText(context, "You'll see less like this", Toast.LENGTH_SHORT).show()
            dismiss()
        },
    )
}

@Composable
private fun feedbackTint(isActive: Boolean) =
    if (isActive) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurface
    }

/**
 * Bumps the content once each time the user says "more of this" about [videoId]. The scale is
 * read in the graphics layer, so the animation never recomposes the tile.
 */
fun Modifier.moreOfThisPulse(videoId: String): Modifier = composed {
    val feedbackState = LocalAppContainer.current.feedbackState
    val scale = remember { Animatable(1f) }
    LaunchedEffect(videoId) {
        feedbackState.morePulses.collect { pulsedVideoId ->
            if (pulsedVideoId == videoId) {
                scale.animateTo(PULSE_SCALE, tween(PULSE_UP_MS))
                scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
            }
        }
    }
    graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}
