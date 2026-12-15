package dev.letsmoe.drift.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.icons.DriftIcons

private const val COLOR_FILL_MS = 220
private const val SWAP_FADE_MS = 90
private const val POP_START_SCALE = 0.5f
private const val POP_EXIT_SCALE = 0.8f

/**
 * An icon button whose icon swaps with a springy pop and whose tint fills with colour when
 * [isOn] turns true. The first composition shows the state without animating.
 */
@Composable
fun PopToggleIcon(
    isOn: Boolean,
    onIcon: ImageVector,
    offIcon: ImageVector,
    onDescription: String,
    offDescription: String,
    onTint: Color,
    offTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint by animateColorAsState(
        targetValue = if (isOn) onTint else offTint,
        animationSpec = tween(COLOR_FILL_MS),
        label = "toggleTint",
    )
    IconButton(onClick = onClick, modifier = modifier) {
        AnimatedContent(
            targetState = isOn,
            transitionSpec = {
                val popIn = scaleIn(
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                    initialScale = POP_START_SCALE,
                ) + fadeIn(tween(SWAP_FADE_MS))
                val shrinkOut = scaleOut(tween(SWAP_FADE_MS), targetScale = POP_EXIT_SCALE) + fadeOut(tween(SWAP_FADE_MS))
                popIn togetherWith shrinkOut
            },
            label = "toggleIcon",
        ) { showingOn ->
            if (showingOn) {
                Icon(imageVector = onIcon, contentDescription = onDescription, tint = tint)
                return@AnimatedContent
            }
            Icon(imageVector = offIcon, contentDescription = offDescription, tint = tint)
        }
    }
}

/** The heart of a track; it answers at once because the library state updates before the core does. */
@Composable
fun LikeButton(
    track: Track,
    kind: ItemKind,
    modifier: Modifier = Modifier,
    idleTint: Color = MaterialTheme.colorScheme.onSurface,
) {
    val library = LocalAppContainer.current.libraryState
    val likedVideoIds by library.likedVideoIds.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(track.videoId) { library.ensureRatings(listOf(track.videoId)) }
    val isLiked = track.videoId in likedVideoIds

    PopToggleIcon(
        isOn = isLiked,
        onIcon = DriftIcons.Heart.filled,
        offIcon = DriftIcons.Heart.outline,
        onDescription = "Unlike",
        offDescription = "Like",
        onTint = MaterialTheme.colorScheme.primary,
        offTint = idleTint,
        onClick = {
            haptics.performHapticFeedback(if (isLiked) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
            library.toggleLike(track, kind)
        },
        modifier = modifier,
    )
}

/** A plus that opens the playlist picker and turns into a check while the track is in any playlist. */
@Composable
fun AddToPlaylistButton(
    track: Track,
    modifier: Modifier = Modifier,
    idleTint: Color = MaterialTheme.colorScheme.onSurface,
) {
    val library = LocalAppContainer.current.libraryState
    val membership by library.membership.collectAsStateWithLifecycle()
    var showPicker by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { library.preloadMembership() }

    PopToggleIcon(
        isOn = membership.isInAnyPlaylist(track.videoId),
        onIcon = DriftIcons.Check.outline,
        offIcon = DriftIcons.Add.outline,
        onDescription = "Saved to a playlist, change playlists",
        offDescription = "Add to playlist",
        onTint = MaterialTheme.colorScheme.primary,
        offTint = idleTint,
        onClick = { showPicker = true },
        modifier = modifier,
    )
    if (showPicker) {
        PlaylistPickerSheet(tracks = listOf(track), onDismiss = { showPicker = false })
    }
}
