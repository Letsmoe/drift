package dev.letsmoe.drift.ui.screens.discover

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.letsmoe.drift.core.model.DiscoverItem
import dev.letsmoe.drift.core.model.Thumbnail
import dev.letsmoe.drift.core.model.bestFor
import dev.letsmoe.drift.discover.PreviewPlayback
import dev.letsmoe.drift.ui.LocalBottomOverlayPadding
import dev.letsmoe.drift.ui.components.CoverFill
import dev.letsmoe.drift.ui.player.rememberCoverColor
import dev.letsmoe.drift.ui.theme.Canvas
import dev.letsmoe.drift.ui.theme.DriftTheme
import kotlin.math.abs

// The backdrop only needs colors, so a tiny thumbnail scaled up is blurry even where blur() is not drawn.
private const val BACKDROP_THUMBNAIL_PIXELS = 64
private const val COVER_REQUEST_DP = 360
private val BackdropBlur = 40.dp
private val CoverCorner = 20.dp

// How far each layer lags behind the page while it scrolls, as a share of the page height.
private const val COVER_PARALLAX = 0.22f
private const val BACKDROP_PARALLAX = 0.4f
private const val BACKDROP_OVERSCAN = 1.3f
private const val COVER_SHRINK = 0.1f
private const val TEXT_FADE_SPEED = 1.4f
private const val TINT_ALPHA = 0.55f
private const val SCRIM_ALPHA = 0.9f

/**
 * One song of the feed: the blurred cover as a tinted backdrop, a big cover, the song, what the
 * recommender thinks of it and the actions. [pageOffset] is how far this page is from the one
 * resting on screen (negative below, positive above); it only drives the layers' parallax and is
 * read while drawing, so scrolling recomposes nothing.
 */
@Composable
fun DiscoverPage(
    discoverItem: DiscoverItem,
    isActive: Boolean,
    pageOffset: () -> Float,
    playback: State<PreviewPlayback>,
    actions: DiscoverPageActions,
    modifier: Modifier = Modifier,
) {
    val track = discoverItem.track
    var likePops by remember { mutableIntStateOf(0) }
    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        PageBackdrop(coverThumbnails = track.thumbnails, pageOffset = pageOffset)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = (1f - abs(pageOffset()) * TEXT_FADE_SPEED).coerceIn(0f, 1f) }
                .statusBarsPadding()
                .padding(top = HEADER_HEIGHT)
                .padding(start = 20.dp, end = 12.dp, bottom = LocalBottomOverlayPadding.current + 12.dp),
        ) {
            PageCover(
                discoverItem = discoverItem,
                pageOffset = pageOffset,
                playback = playback,
                likePops = likePops,
                onTap = actions.onTogglePlayback,
                onDoubleTap = {
                    actions.onDoubleTapLike()
                    likePops += 1
                },
                modifier = Modifier.weight(1f).fillMaxWidth().padding(end = 8.dp),
            )
            PageInfo(
                discoverItem = discoverItem,
                isActive = isActive,
                playback = playback,
                actions = actions,
                modifier = Modifier.padding(top = 16.dp),
            )
            PlayFullSongButton(
                onClick = actions.onPlayFullSong,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp, end = 8.dp),
            )
        }
    }
}

/** What a page can ask for; the screen answers through the ViewModel. */
data class DiscoverPageActions(
    val onTogglePlayback: () -> Unit,
    val onDoubleTapLike: () -> Unit,
    val onMoreOfThis: () -> Unit,
    val onLessLikeThis: () -> Unit,
    val onPlayFullSong: () -> Unit,
)

/** Room the screen's own header takes above the pages' content. */
val HEADER_HEIGHT = 56.dp

@Composable
private fun PageBackdrop(coverThumbnails: List<Thumbnail>, pageOffset: () -> Float) {
    val tint = rememberCoverColor(coverThumbnails.bestFor(BACKDROP_THUMBNAIL_PIXELS)?.url)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = pageOffset() * size.height * BACKDROP_PARALLAX
                scaleX = BACKDROP_OVERSCAN
                scaleY = BACKDROP_OVERSCAN
            },
    ) {
        AsyncImage(
            model = coverThumbnails.bestFor(BACKDROP_THUMBNAIL_PIXELS)?.url,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().blur(BackdropBlur),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val brush = Brush.verticalGradient(
                        listOf(tint.value.copy(alpha = TINT_ALPHA), Canvas.copy(alpha = SCRIM_ALPHA)),
                    )
                    drawRect(brush)
                },
        )
    }
}

@Composable
private fun PageCover(
    discoverItem: DiscoverItem,
    pageOffset: () -> Float,
    playback: State<PreviewPlayback>,
    likePops: Int,
    onTap: () -> Unit,
    onDoubleTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = discoverItem.track
    Box(
        modifier = modifier
            .graphicsLayer {
                val offset = pageOffset()
                translationY = offset * size.height * COVER_PARALLAX
                val scale = 1f - abs(offset) * COVER_SHRINK
                scaleX = scale
                scaleY = scale
            }
            .pointerInput(onTap, onDoubleTap) {
                detectTapGestures(onTap = { onTap() }, onDoubleTap = { onDoubleTap() })
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .aspectRatio(1f, matchHeightConstraintsFirst = true),
        ) {
            CoverFill(
                thumbnails = track.thumbnails,
                requestSize = COVER_REQUEST_DP.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .shadow(elevation = 24.dp, shape = RoundedCornerShape(CoverCorner)),
                shape = RoundedCornerShape(CoverCorner),
            )
            PreviewRing(
                videoId = track.videoId,
                playback = playback,
                onToggle = onTap,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.35f)),
            )
        }
        HeartBurst(pops = likePops)
    }
}

@Composable
private fun PageInfo(
    discoverItem: DiscoverItem,
    isActive: Boolean,
    playback: State<PreviewPlayback>,
    actions: DiscoverPageActions,
    modifier: Modifier = Modifier,
) {
    val track = discoverItem.track
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.artistNames,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = discoverItem.item.reason.text,
                style = MaterialTheme.typography.labelMedium,
                color = DriftTheme.colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            PreviewLyricLine(
                track = track,
                isActive = isActive,
                playback = playback,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        DiscoverActions(
            track = track,
            onMoreOfThis = actions.onMoreOfThis,
            onLessLikeThis = actions.onLessLikeThis,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}
