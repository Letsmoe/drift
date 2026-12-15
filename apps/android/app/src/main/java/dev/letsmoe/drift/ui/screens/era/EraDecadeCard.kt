package dev.letsmoe.drift.ui.screens.era

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.letsmoe.drift.era.EraLook
import dev.letsmoe.drift.era.eraLabel
import dev.letsmoe.drift.era.eraPalette
import dev.letsmoe.drift.era.readableInk
import dev.letsmoe.drift.ui.components.pressScaleClickable

internal val EraCardWidth = 176.dp
internal val EraCardHeight = 240.dp
private val CardShape = RoundedCornerShape(28.dp)
private const val ASIDE_SCALE = 0.86f
private const val ASIDE_ALPHA = 0.6f
private const val BORDER_ALPHA = 0.14f
private const val CHOSEN_BORDER_ALPHA = 0.5f

/**
 * One decade as a big card with its own look. [centeredness] is read while drawing: 1 when the
 * card sits in the middle of the row, 0 when it is a card away, so the cards swell and light up as
 * the row slides under the user's thumb without recomposing anything.
 */
@Composable
fun EraDecadeCard(
    decade: Int,
    centeredness: () -> Float,
    isPlaying: Boolean,
    isStarting: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = eraPalette(decade)
    val ink = eraColor(readableInk(palette.bottom))
    val brush = Brush.verticalGradient(listOf(eraColor(palette.top), eraColor(palette.bottom)))
    Box(
        modifier = modifier
            .width(EraCardWidth)
            .height(EraCardHeight)
            .graphicsLayer {
                val chosen = centeredness()
                val scale = ASIDE_SCALE + (1f - ASIDE_SCALE) * chosen
                scaleX = scale
                scaleY = scale
                alpha = ASIDE_ALPHA + (1f - ASIDE_ALPHA) * chosen
            }
            .pulsing(isStarting)
            .pressScaleClickable(onClick = onClick)
            .clip(CardShape)
            .background(brush)
            .border(1.dp, Color.White.copy(alpha = BORDER_ALPHA), CardShape),
    ) {
        EraDecadeArt(palette = palette, reveal = centeredness)
        Column(modifier = Modifier.align(Alignment.BottomStart).padding(start = 18.dp, end = 12.dp, bottom = 18.dp)) {
            Text(text = eraLabel(decade), style = eraTitleStyle(palette.look), color = ink, maxLines = 1)
            Text(
                text = palette.tagline,
                style = MaterialTheme.typography.labelMedium,
                color = ink.copy(alpha = 0.85f),
                maxLines = 1,
            )
        }
        if (isPlaying) {
            PlayingBadge(modifier = Modifier.align(Alignment.TopStart).padding(12.dp))
        }
    }
}

@Composable
private fun PlayingBadge(modifier: Modifier = Modifier) {
    Text(
        text = "Playing",
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = Color.White,
        modifier = modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.5f))
            .border(1.dp, Color.White.copy(alpha = CHOSEN_BORDER_ALPHA), CircleShape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** The type of a decade's number: a script for the diner, a serif for the disco, a neon glow for the 80s. */
internal fun eraTitleStyle(look: EraLook): TextStyle {
    return when (look) {
        EraLook.Diner -> TextStyle(fontFamily = FontFamily.Cursive, fontWeight = FontWeight.Bold, fontSize = 46.sp)
        EraLook.Psychedelic -> TextStyle(
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Black,
            fontStyle = FontStyle.Italic,
            fontSize = 42.sp,
        )
        EraLook.Disco -> TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 42.sp)
        EraLook.Synthwave -> TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Black,
            fontStyle = FontStyle.Italic,
            fontSize = 42.sp,
            shadow = Shadow(color = Color(0xFFFF2E93), blurRadius = 24f),
        )
        EraLook.Grunge -> TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 38.sp)
        EraLook.Chrome -> TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Bold,
            fontSize = 40.sp,
            shadow = Shadow(color = Color(0xFF062B6E), blurRadius = 10f),
        )
        EraLook.Flat -> TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Light, fontSize = 42.sp)
        EraLook.Modern -> TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.ExtraLight,
            fontSize = 40.sp,
            letterSpacing = 2.sp,
        )
    }
}
