package dev.letsmoe.drift.ui.screens.artist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.Thumbnail
import dev.letsmoe.drift.ui.components.CoverFill

val ArtistHeroHeight = 360.dp
private val HeroRequestMinWidth = 480.dp
private val WidePageMinWidth = 600.dp
private val WideHeroMinHeight = 240.dp
private const val WIDE_HERO_HEIGHT_FRACTION = 0.45f

/**
 * How tall the artist image is on a page of the given size. On a phone it is about square; on a
 * wide page (a tablet, or the pane beside the player) a square would fill the screen, so it
 * becomes a banner of part of the page's height.
 */
fun artistHeroHeight(pageWidth: Dp, pageHeight: Dp): Dp {
    if (pageWidth < WidePageMinWidth) {
        return ArtistHeroHeight
    }
    return (pageHeight * WIDE_HERO_HEIGHT_FRACTION).coerceIn(WideHeroMinHeight, ArtistHeroHeight)
}

/** Full-bleed artist image fading into the background, with the name bottom-left. */
@Composable
fun ArtistHero(
    name: String,
    thumbnails: List<Thumbnail>,
    height: Dp,
    width: Dp,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxWidth().height(height)) {
        CoverFill(
            thumbnails = thumbnails,
            requestSize = width.coerceAtLeast(HeroRequestMinWidth),
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(0.dp),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.35f),
                        0.45f to Color.Transparent,
                        1.0f to Color.Transparent,
                    ),
                ),
        )
        Text(
            text = name,
            style = MaterialTheme.typography.displaySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        )
    }
}
