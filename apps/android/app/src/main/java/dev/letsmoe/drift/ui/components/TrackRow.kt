package dev.letsmoe.drift.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.DownloadState
import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.formatDuration
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.theme.DriftTheme

/**
 * A track list row: cover, title, "Artist • Album", a playing indicator when it is the current
 * track and a "more" button that opens the [TrackActionSheet]. Swiping the row to the right opens
 * the playlist picker (see [SwipeToSaveRow]); a long press opens the action sheet.
 *
 * @param subtitle replaces the default "Artist • Album" line (e.g. only the artist on album pages).
 * @param showCover hide the cover for album track lists.
 * @param trackNumber shows a number slot before the cover (album and artist lists); the playing
 * indicator replaces the number for the current track.
 * @param showDuration shows the track length before the "more" button.
 * @param trailing extra content before the "more" button, e.g. a drag handle.
 * @param onRemoveFromPlaylist adds "Remove from playlist" to the action sheet.
 * @param detail extra content under the subtitle, e.g. the lyric line a search matched.
 * @param swipeToSave turns the swipe to the right off for rows that have swipes of their own or
 * that do something else with a song, like adding it to a jam.
 * @param longPressOpensActions turns the long press off for rows where it starts a drag; the
 * "more" button still opens the action sheet.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRow(
    track: Track,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ItemKind = ItemKind.Song,
    subtitle: String = trackSubtitle(track),
    showCover: Boolean = true,
    trackNumber: Int? = null,
    showDuration: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    detail: (@Composable () -> Unit)? = null,
    swipeToSave: Boolean = true,
    longPressOpensActions: Boolean = true,
) {
    val container = LocalAppContainer.current
    val currentTrack by container.playerController.currentTrack.collectAsStateWithLifecycle()
    val isPlaying by container.playerController.isPlaying.collectAsStateWithLifecycle()
    val likedVideoIds by container.libraryState.likedVideoIds.collectAsStateWithLifecycle()
    val downloadState by rememberDownloadState(track.videoId)
    val hiddenItems by container.hiddenState.items.collectAsStateWithLifecycle()
    val unavailableVideoIds by container.unavailableState.videoIds.collectAsStateWithLifecycle()
    var showActions by remember { mutableStateOf(false) }
    var showPlaylistPicker by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current

    val isCurrent = currentTrack?.videoId == track.videoId
    val isHidden = kind != ItemKind.Episode && hiddenItems.hides(track)
    val isUnavailable = kind != ItemKind.Episode && track.videoId in unavailableVideoIds
    val titleColor = if (isCurrent) DriftTheme.colors.accent else MaterialTheme.colorScheme.onSurface

    SwipeToSaveRow(onSave = { showPlaylistPicker = true }, enabled = swipeToSave) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .dimmed(isHidden || isUnavailable)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = longClickAction(longPressOpensActions) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        showActions = true
                    },
                )
                .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (trackNumber != null) {
                TrackNumber(number = trackNumber, isCurrent = isCurrent, isPlaying = isPlaying)
            }
            if (showCover) {
                TrackCover(track = track, isCurrent = isCurrent && trackNumber == null, isPlaying = isPlaying)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TrackSubtitleLine(
                    subtitle = subtitle,
                    isHidden = isHidden,
                    isUnavailable = isUnavailable,
                    isLiked = track.videoId in likedVideoIds,
                    downloadState = downloadState,
                )
                detail?.invoke()
            }
            if (showDuration && track.durationSeconds > 0) {
                Text(
                    text = formatDuration(track.durationSeconds),
                    style = MaterialTheme.typography.bodySmall,
                    color = DriftTheme.colors.textDim,
                )
            }
            trailing?.invoke()
            IconButton(onClick = { showActions = true }) {
                Icon(DriftIcons.More.outline, contentDescription = "More", tint = DriftTheme.colors.textMuted)
            }
        }
    }

    if (showActions) {
        TrackActionSheet(
            track = track,
            kind = kind,
            onDismiss = { showActions = false },
            onRemoveFromPlaylist = onRemoveFromPlaylist,
        )
    }
    if (showPlaylistPicker) {
        PlaylistPickerSheet(tracks = listOf(track), onDismiss = { showPlaylistPicker = false })
    }
}

private fun longClickAction(enabled: Boolean, action: () -> Unit): (() -> Unit)? {
    if (!enabled) {
        return null
    }
    return action
}

private val subtitleMarkSize = 14.dp

/**
 * The subtitle with the row's status marks (hidden, unavailable, liked, downloaded) in front of it,
 * so they take no width from the title.
 */
@Composable
private fun TrackSubtitleLine(
    subtitle: String,
    isHidden: Boolean,
    isUnavailable: Boolean,
    isLiked: Boolean,
    downloadState: DownloadState,
) {
    val hasMarks = isHidden || isUnavailable || isLiked || downloadState != DownloadState.None
    if (subtitle.isEmpty() && !hasMarks) {
        return
    }
    Row(
        modifier = Modifier.padding(top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (isHidden) {
            HiddenMark(modifier = Modifier.size(subtitleMarkSize))
        }
        if (isUnavailable) {
            UnavailableMark(modifier = Modifier.size(subtitleMarkSize))
        }
        if (isLiked) {
            Icon(
                imageVector = DriftIcons.Heart.filled,
                contentDescription = "Liked",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(subtitleMarkSize),
            )
        }
        DownloadMark(state = downloadState, modifier = Modifier.size(subtitleMarkSize))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = DriftTheme.colors.textDim,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TrackNumber(number: Int, isCurrent: Boolean, isPlaying: Boolean) {
    Box(modifier = Modifier.width(28.dp), contentAlignment = Alignment.Center) {
        if (isCurrent) {
            PlayingIndicator(isPlaying = isPlaying, color = DriftTheme.colors.accent, size = 16.dp)
            return@Box
        }
        Text(
            text = number.toString(),
            style = MaterialTheme.typography.bodyMedium,
            color = DriftTheme.colors.textDim,
        )
    }
}

@Composable
private fun TrackCover(track: Track, isCurrent: Boolean, isPlaying: Boolean) {
    Box(contentAlignment = Alignment.Center) {
        Cover(thumbnails = track.thumbnails, size = 48.dp)
        if (isCurrent) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                PlayingIndicator(isPlaying = isPlaying, color = DriftTheme.colors.accent)
            }
        }
    }
}
