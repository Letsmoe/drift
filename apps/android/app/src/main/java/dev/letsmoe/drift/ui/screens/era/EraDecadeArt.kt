package dev.letsmoe.drift.ui.screens.era

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import dev.letsmoe.drift.R
import dev.letsmoe.drift.era.EraLook
import dev.letsmoe.drift.era.EraPalette

private const val ASIDE_ZOOM = 1.08f
private const val SCRIM_ALPHA = 0.62f

/** Turns the opaque ARGB colours of the era model into Compose colours. */
internal fun eraColor(argb: Long): Color = Color(argb.toInt())

/** The ink of a decade card's label: light, as the artwork darkens towards the bottom. */
internal val EraCardInk = Color.White

/**
 * The illustration on a decade's card, with a scrim at the bottom so the label stays readable.
 * [reveal] is 0 while the card sits aside and 1 when it is the chosen one; the picture settles from
 * a slight zoom as it is chosen.
 */
@Composable
fun EraDecadeArt(palette: EraPalette, reveal: () -> Float, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize()) {
        Image(
            painter = painterResource(eraArtwork(palette.look)),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val zoom = ASIDE_ZOOM - (ASIDE_ZOOM - 1f) * reveal()
                    scaleX = zoom
                    scaleY = zoom
                },
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.5f to Color.Transparent,
                        1f to Color.Black.copy(alpha = SCRIM_ALPHA),
                    ),
                ),
        )
    }
}

@DrawableRes
internal fun eraArtwork(look: EraLook): Int {
    return when (look) {
        EraLook.Diner -> R.drawable.era_50s
        EraLook.Psychedelic -> R.drawable.era_60s
        EraLook.Disco -> R.drawable.era_70s
        EraLook.Synthwave -> R.drawable.era_80s
        EraLook.Grunge -> R.drawable.era_90s
        EraLook.Chrome -> R.drawable.era_00s
        EraLook.Flat -> R.drawable.era_10s
        EraLook.Modern -> R.drawable.era_20s
    }
}
