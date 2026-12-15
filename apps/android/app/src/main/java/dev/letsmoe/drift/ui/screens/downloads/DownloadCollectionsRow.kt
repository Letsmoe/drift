package dev.letsmoe.drift.ui.screens.downloads

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.CollectionKind
import dev.letsmoe.drift.core.model.DownloadCollection
import dev.letsmoe.drift.core.model.SmartDownloadStatus
import dev.letsmoe.drift.ui.components.Cover
import dev.letsmoe.drift.ui.components.CoverMosaic
import dev.letsmoe.drift.ui.components.SparkleBadge
import dev.letsmoe.drift.ui.components.StorageBar
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.theme.DriftTheme

private val CardWidth = 144.dp
private val TileShape = RoundedCornerShape(18.dp)
private const val CHIP_ALPHA = 0.6f
private const val RING_ANIMATION_MS = 400

private val LikesGradient = listOf(Color(0xFF6D28D9), Color(0xFFDB2777))

/** The collections kept downloaded as a row of cover cards that scrolls sideways. */
@Composable
fun DownloadCollectionsRow(
    collections: List<DownloadCollection>,
    sources: CoverSources,
    smartStatus: SmartDownloadStatus,
    onOpen: (DownloadCollection) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        items(collections, key = { collection -> "collection-${collection.kind}-${collection.id}" }) { collection ->
            CollectionCard(
                collection = collection,
                cover = resolveCollectionCover(collection, sources),
                smartStatus = smartStatus,
                onClick = { onOpen(collection) },
                modifier = Modifier.animateItem(),
            )
        }
    }
}

@Composable
private fun CollectionCard(
    collection: DownloadCollection,
    cover: CollectionCover,
    smartStatus: SmartDownloadStatus,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.width(CardWidth).pressScaleClickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CollectionTile(collection = collection, cover = cover, smartStatus = smartStatus)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = collection.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = collectionSubtitle(collection),
                style = MaterialTheme.typography.bodySmall,
                color = DriftTheme.colors.textDim,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CollectionTile(collection: DownloadCollection, cover: CollectionCover, smartStatus: SmartDownloadStatus) {
    Box(modifier = Modifier.size(CardWidth).clip(TileShape)) {
        TileArtwork(collection = collection, cover = cover)
        if (collection.kind == CollectionKind.Smart) {
            SmartLimitBar(status = smartStatus, modifier = Modifier.align(Alignment.BottomCenter))
        }
        if (collection.kind == CollectionKind.SmartPlaylist) {
            SparkleBadge(modifier = Modifier.align(Alignment.BottomStart).padding(8.dp))
        }
        ProgressChip(collection = collection, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp))
    }
}

@Composable
private fun TileArtwork(collection: DownloadCollection, cover: CollectionCover) {
    when (cover) {
        is CollectionCover.Single ->
            Cover(thumbnails = cover.thumbnails, size = CardWidth, shape = RectangleShape)
        is CollectionCover.Mosaic -> CoverMosaic(coverThumbnails = cover.covers, size = CardWidth)
        CollectionCover.Placeholder -> KindTile(kind = collection.kind)
    }
}

/** A tile for a collection with no artwork: a gradient and a large icon for its kind. */
@Composable
private fun KindTile(kind: CollectionKind) {
    Box(
        modifier = Modifier.fillMaxSize().background(Brush.linearGradient(tileColors(kind))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = tileIcon(kind),
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.9f),
            modifier = Modifier.size(44.dp),
        )
    }
}

@Composable
private fun tileColors(kind: CollectionKind): List<Color> {
    val primary = MaterialTheme.colorScheme.primary
    val surface = DriftTheme.colors.surfaceRaised
    return when (kind) {
        CollectionKind.Likes -> LikesGradient
        CollectionKind.Smart -> listOf(primary.copy(alpha = 0.85f), primary.copy(alpha = 0.25f))
        CollectionKind.SmartPlaylist -> listOf(primary.copy(alpha = 0.45f), surface)
        else -> listOf(DriftTheme.colors.surfaceHover, surface)
    }
}

private fun tileIcon(kind: CollectionKind): ImageVector {
    return when (kind) {
        CollectionKind.Album -> DriftIcons.Album.filled
        CollectionKind.Likes -> DriftIcons.Heart.filled
        CollectionKind.Smart -> DriftIcons.Sparkle.filled
        else -> DriftIcons.Playlist.filled
    }
}

@Composable
private fun SmartLimitBar(status: SmartDownloadStatus, modifier: Modifier = Modifier) {
    StorageBar(
        fraction = status.usedFraction,
        barHeight = 6.dp,
        modifier = modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
    )
}

/** A ring that fills while the collection downloads and turns into a check once every song is there. */
@Composable
private fun ProgressChip(collection: DownloadCollection, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(28.dp).clip(CircleShape).background(Color.Black.copy(alpha = CHIP_ALPHA)),
        contentAlignment = Alignment.Center,
    ) {
        if (collection.isComplete) {
            Icon(
                imageVector = DriftIcons.Check.outline,
                contentDescription = "Downloaded",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            return@Box
        }
        CollectionRing(fraction = collection.fraction, size = 18.dp)
    }
}

@Composable
private fun CollectionRing(fraction: Float, size: Dp) {
    val animatedFraction by animateFloatAsState(
        targetValue = fraction,
        animationSpec = tween(RING_ANIMATION_MS, easing = LinearEasing),
        label = "collectionRing",
    )
    CircularProgressIndicator(
        progress = { animatedFraction },
        modifier = Modifier.size(size),
        strokeWidth = 2.5.dp,
        color = Color.White,
        trackColor = Color.White.copy(alpha = 0.25f),
        gapSize = 0.dp,
    )
}
