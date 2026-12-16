package dev.letsmoe.drift.ui.screens.era

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.RowScope
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import dev.letsmoe.drift.R
import dev.letsmoe.drift.era.EraPalette
import dev.letsmoe.drift.era.genreTileColors
import dev.letsmoe.drift.ui.components.pressScale
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing

private const val COLUMNS = 3
private const val TILE_COLOR_MS = 650
private const val TILE_PRESSED_SCALE = 0.95f
private const val CHOSEN_TILE_SCALE = 1.04f
private const val DECADE_WASH_ALPHA = 0.3f
private const val LABEL_SCRIM_ALPHA = 0.6f
private val TileHeight = 76.dp
private val TileShape = RoundedCornerShape(20.dp)

/**
 * The genres as colourful tiles, three to a row. Every tile keeps its own hue but leans toward the
 * colours of [palette], so the grid changes with the decade chosen above it.
 */
@Composable
fun EraGenreGrid(
    genres: List<String>,
    selectedGenre: String?,
    palette: EraPalette,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((rowIndex, rowGenres) in genres.chunked(COLUMNS).withIndex()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for ((columnIndex, genre) in rowGenres.withIndex()) {
                    EraGenreTile(
                        genre = genre,
                        isSelected = genre == selectedGenre,
                        palette = palette,
                        enterIndex = rowIndex * COLUMNS + columnIndex,
                        onClick = { onSelect(genre) },
                        modifier = Modifier.weight(1f),
                    )
                }
                FillRow(missing = COLUMNS - rowGenres.size)
            }
        }
    }
}

@Composable
private fun RowScope.FillRow(missing: Int) {
    repeat(missing) {
        Spacer(modifier = Modifier.weight(1f))
    }
}

@Composable
private fun EraGenreTile(
    genre: String,
    isSelected: Boolean,
    palette: EraPalette,
    enterIndex: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val colors = genreTileColors(genre, palette)
    val top by animateColorAsState(eraColor(colors.top), tween(TILE_COLOR_MS, easing = EmphasizedEasing), label = "tileTop")
    val bottom by animateColorAsState(eraColor(colors.bottom), tween(TILE_COLOR_MS, easing = EmphasizedEasing), label = "tileBottom")
    var emphasisTarget = 0f
    if (isSelected) {
        emphasisTarget = 1f
    }
    val emphasis by animateFloatAsState(emphasisTarget, spring(dampingRatio = 0.65f, stiffness = 450f), label = "tileEmphasis")
    Box(
        modifier = modifier
            .eraRiseIn(enterIndex)
            .graphicsLayer {
                val scale = 1f + (CHOSEN_TILE_SCALE - 1f) * emphasis
                scaleX = scale
                scaleY = scale
            }
            .pressScale(interactionSource, TILE_PRESSED_SCALE)
            .height(TileHeight)
            .clip(TileShape)
            .drawBehind { drawTileBackdrop(top, bottom) }
            .clickable(interactionSource = interactionSource, indication = LocalIndication.current, onClick = onClick),
    ) {
        GenreArtwork(genre = genre, top = top, bottom = bottom)
        Box(modifier = Modifier.matchParentSize().border(2.dp, Color.White.copy(alpha = emphasis), TileShape))
        Text(
            text = genre,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 10.dp, end = 8.dp),
        )
        CheckDot(emphasis = emphasis, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp))
    }
}

/** The genre's illustration under a light wash of the decade's colours and a fade for the label. */
@Composable
private fun BoxScope.GenreArtwork(genre: String, top: Color, bottom: Color) {
    val artwork = genreArtwork(genre)
    if (artwork == null) {
        return
    }
    Image(
        painter = painterResource(artwork),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.matchParentSize(),
    )
    Box(
        modifier = Modifier
            .matchParentSize()
            .drawBehind {
                drawRect(
                    Brush.linearGradient(
                        listOf(top.copy(alpha = DECADE_WASH_ALPHA), bottom.copy(alpha = DECADE_WASH_ALPHA)),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height),
                    ),
                )
                drawRect(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = LABEL_SCRIM_ALPHA)))
            },
    )
}

@DrawableRes
private fun genreArtwork(genre: String): Int? {
    return when (genre) {
        "Rock" -> R.drawable.genre_rock
        "Pop" -> R.drawable.genre_pop
        "Hip hop" -> R.drawable.genre_hiphop
        "R&B" -> R.drawable.genre_rnb
        "Soul" -> R.drawable.genre_soul
        "Funk" -> R.drawable.genre_funk
        "Disco" -> R.drawable.genre_disco
        "Jazz" -> R.drawable.genre_jazz
        "Blues" -> R.drawable.genre_blues
        "Country" -> R.drawable.genre_country
        "Folk" -> R.drawable.genre_folk
        "Reggae" -> R.drawable.genre_reggae
        "Electronic" -> R.drawable.genre_electronic
        "House" -> R.drawable.genre_house
        "Punk" -> R.drawable.genre_punk
        "Metal" -> R.drawable.genre_metal
        "Indie" -> R.drawable.genre_indie
        "Classical" -> R.drawable.genre_classical
        else -> null
    }
}

private fun DrawScope.drawTileBackdrop(top: Color, bottom: Color) {
    drawRect(Brush.linearGradient(listOf(top, bottom), start = Offset.Zero, end = Offset(size.width, size.height)))
    drawCircle(Color.White.copy(alpha = 0.13f), radius = size.height * 0.62f, center = Offset(size.width * 0.9f, size.height * 0.05f))
    drawCircle(Color.White.copy(alpha = 0.08f), radius = size.height * 0.36f, center = Offset(size.width * 0.78f, size.height * 0.95f))
}

@Composable
private fun CheckDot(emphasis: Float, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(20.dp)
            .graphicsLayer {
                alpha = emphasis
                scaleX = emphasis
                scaleY = emphasis
            }
            .clip(CircleShape)
            .background(Color.White),
        contentAlignment = Alignment.Center,
    ) {
        Icon(DriftIcons.Check.filled, contentDescription = null, tint = Color.Black, modifier = Modifier.size(13.dp))
    }
}
