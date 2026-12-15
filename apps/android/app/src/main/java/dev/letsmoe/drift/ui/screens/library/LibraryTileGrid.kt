package dev.letsmoe.drift.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.library.LibraryTile
import dev.letsmoe.drift.library.LibraryTileKind
import dev.letsmoe.drift.ui.components.PlayingIndicator
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.components.rememberAppearProgress
import dev.letsmoe.drift.ui.components.rememberIsContextCurrent
import dev.letsmoe.drift.ui.components.rememberIsContextPlaying
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.theme.DriftTheme

private const val TILES_PER_ROW = 2
private val TileHeight = 68.dp
private val TileSpacing = 10.dp
private const val TILE_BACKGROUND_ALPHA = 0.12f
private const val ICON_BACKGROUND_ALPHA = 0.22f
private const val ENTER_RISE_DP = 14

/** The tiles of [libraryTiles] in a two column grid; they rise in one after another the first time they show. */
@Composable
fun LibraryTileGrid(tiles: List<LibraryTile>, onTileClick: (LibraryTileKind) -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(TileSpacing),
    ) {
        for ((rowIndex, rowTiles) in tiles.chunked(TILES_PER_ROW).withIndex()) {
            Row(horizontalArrangement = Arrangement.spacedBy(TileSpacing)) {
                for ((columnIndex, tile) in rowTiles.withIndex()) {
                    LibraryTileCard(
                        tile = tile,
                        enterIndex = rowIndex * TILES_PER_ROW + columnIndex,
                        onClick = { onTileClick(tile.kind) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryTileCard(tile: LibraryTile, enterIndex: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tint = tileTint(tile.kind)
    val enterProgress = rememberAppearProgress(enterIndex)
    val risePixels = with(LocalDensity.current) { ENTER_RISE_DP.dp.toPx() }
    Row(
        modifier = modifier
            .graphicsLayer {
                alpha = enterProgress.value
                translationY = (1f - enterProgress.value) * risePixels
            }
            .height(TileHeight)
            .clip(RoundedCornerShape(16.dp))
            .pressScaleClickable(onClick = onClick)
            .background(tint.copy(alpha = TILE_BACKGROUND_ALPHA))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TileIcon(tile = tile, tint = tint)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = tile.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = tile.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = DriftTheme.colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (tile.kind == LibraryTileKind.LikedSongs) {
            LikedPlayingMark(tint = tint)
        }
    }
}

@Composable
private fun LikedPlayingMark(tint: Color) {
    val isCurrent = rememberIsContextCurrent("liked")
    if (!isCurrent) {
        return
    }
    val isPlaying = rememberIsContextPlaying("liked")
    PlayingIndicator(isPlaying = isPlaying, color = tint)
}

@Composable
private fun TileIcon(tile: LibraryTile, tint: Color) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(40.dp)) {
        TileGlyphHalo(kind = tile.kind, isLive = tile.isLive, tint = tint)
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(tint.copy(alpha = ICON_BACKGROUND_ALPHA)),
            contentAlignment = Alignment.Center,
        ) {
            TileGlyph(kind = tile.kind, isLive = tile.isLive, tint = tint)
        }
    }
}

@Composable
private fun TileGlyph(kind: LibraryTileKind, isLive: Boolean, tint: Color) {
    if (kind == LibraryTileKind.SmartPlaylists) {
        TwinklingSparkle(tint = tint)
        return
    }
    Icon(
        imageVector = tileIcon(kind, isLive),
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(20.dp),
    )
}

private fun tileIcon(kind: LibraryTileKind, isLive: Boolean): ImageVector {
    return when (kind) {
        LibraryTileKind.LikedSongs -> DriftIcons.Heart.filled
        LibraryTileKind.Downloads -> DriftIcons.Download.select(isLive)
        LibraryTileKind.History -> DriftIcons.Clock.outline
        LibraryTileKind.Recap -> DriftIcons.Chart.filled
        LibraryTileKind.Jam -> DriftIcons.Radio.select(isLive)
        LibraryTileKind.SmartPlaylists -> DriftIcons.Sparkle.filled
    }
}

private fun tileTint(kind: LibraryTileKind): Color {
    return when (kind) {
        LibraryTileKind.LikedSongs -> Color(0xFF8B7CFF)
        LibraryTileKind.Downloads -> Color(0xFF93A4C9)
        LibraryTileKind.History -> Color(0xFFFBBF24)
        LibraryTileKind.Recap -> Color(0xFFF472B6)
        LibraryTileKind.Jam -> Color(0xFF38BDF8)
        LibraryTileKind.SmartPlaylists -> Color(0xFFFB923C)
    }
}
