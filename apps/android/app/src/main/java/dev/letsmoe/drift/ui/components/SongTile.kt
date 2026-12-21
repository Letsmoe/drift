package dev.letsmoe.drift.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.theme.DriftTheme

private const val SONGS_PER_COLUMN = 4
private const val TILE_PRESSED_SCALE = 0.98f
private const val REASON_ALPHA = 0.75f
private val NextColumnPeek = 40.dp

private val TileHeight = 64.dp
private val TileHeightWithReason = 72.dp

/**
 * A compact song row (cover, title, artist) for quick-pick grids; the playing track takes the cover accent.
 * [reason] adds a line saying why a recommended song is here; [onLongClick] opens its menu.
 */
@Composable
fun SongTile(
    track: Track,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    reason: String = "",
    onLongClick: (() -> Unit)? = null,
) {
    val playerController = LocalAppContainer.current.playerController
    val currentTrack by playerController.currentTrack.collectAsStateWithLifecycle()
    val isPlaying by playerController.isPlaying.collectAsStateWithLifecycle()
    val unavailableVideoIds by LocalAppContainer.current.unavailableState.videoIds.collectAsStateWithLifecycle()
    val isCurrent = currentTrack?.videoId == track.videoId
    val isUnavailable = track.videoId in unavailableVideoIds
    var titleColor = MaterialTheme.colorScheme.onSurface
    if (isCurrent) {
        titleColor = DriftTheme.colors.accent
    }
    var tileHeight = TileHeight
    if (reason.isNotEmpty()) {
        tileHeight = TileHeightWithReason
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(tileHeight)
            .dimmed(isUnavailable)
            .moreOfThisPulse(track.videoId)
            .pressScaleClickable(onClick = onClick, onLongClick = onLongClick, pressedScale = TILE_PRESSED_SCALE)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Cover(thumbnails = track.thumbnails, size = 52.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyLarge,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (isUnavailable) {
                    UnavailableMark(modifier = Modifier.size(14.dp))
                }
                Text(
                    text = track.artistNames,
                    style = MaterialTheme.typography.bodySmall,
                    color = DriftTheme.colors.textDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (reason.isNotEmpty()) {
                Text(
                    text = reason,
                    style = MaterialTheme.typography.labelSmall,
                    color = DriftTheme.colors.textDim.copy(alpha = REASON_ALPHA),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (isCurrent) {
            PlayingIndicator(isPlaying = isPlaying, color = DriftTheme.colors.accent)
        }
    }
}

/**
 * YouTube Music style quick picks: songs stacked four to a column in a horizontally snapping
 * row, with a peek of the next column. [onSongVisible] fires once a song's tile is composed.
 */
@Composable
fun SongGrid(
    tracks: List<Track>,
    onSongClick: (index: Int, track: Track) -> Unit,
    modifier: Modifier = Modifier,
    onSongVisible: (index: Int, track: Track) -> Unit = { _, _ -> },
) {
    val listState = rememberLazyListState()
    val columns = tracks.chunked(SONGS_PER_COLUMN)
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val columnWidth = maxWidth - 16.dp - NextColumnPeek
        LazyRow(
            state = listState,
            flingBehavior = rememberSnapFlingBehavior(listState),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(columns) { columnIndex, columnTracks ->
                Column(modifier = Modifier.width(columnWidth)) {
                    columnTracks.forEachIndexed { rowIndex, track ->
                        val index = columnIndex * SONGS_PER_COLUMN + rowIndex
                        LaunchedEffect(track.videoId) { onSongVisible(index, track) }
                        SongTile(track = track, onClick = { onSongClick(index, track) })
                    }
                }
            }
        }
    }
}
