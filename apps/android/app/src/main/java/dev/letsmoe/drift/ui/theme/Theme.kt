package dev.letsmoe.drift.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Design tokens that Material 3's color scheme has no slot for.
 *
 * [accentState] follows the cover of the playing song (see `rememberPlaybackAccent`); it is read
 * through [accent] so only the places that draw with it update while the colour eases over.
 */
@Immutable
class DriftColors(
    val surfaceRaised: Color = SurfaceRaised,
    val surfaceHover: Color = SurfaceHover,
    val border: Color = Border,
    val borderStrong: Color = BorderStrong,
    val textMuted: Color = TextMuted,
    val textDim: Color = TextDim,
    private val accentState: State<Color>,
) {
    /** Soft colour for playback state: the playing title, indicators, progress, switches that are on. */
    val accent: Color
        get() = accentState.value
}

private val LocalDriftColors = staticCompositionLocalOf<DriftColors> {
    error("DriftColors are provided by DriftAppTheme")
}

/** Access to the extra tokens: `DriftTheme.colors.textDim`. */
object DriftTheme {
    val colors: DriftColors
        @Composable
        @ReadOnlyComposable
        get() = LocalDriftColors.current
}

private val DriftColorScheme = darkColorScheme(
    primary = Ink,
    onPrimary = OnInk,
    primaryContainer = SurfaceHover,
    onPrimaryContainer = TextPrimary,
    secondary = SurfaceHover,
    onSecondary = TextPrimary,
    secondaryContainer = SurfaceHover,
    onSecondaryContainer = TextPrimary,
    tertiary = SoftAccent,
    background = Canvas,
    onBackground = TextPrimary,
    surface = Surface,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceRaised,
    onSurfaceVariant = TextMuted,
    surfaceContainerLowest = Canvas,
    surfaceContainerLow = Surface,
    surfaceContainer = Surface,
    surfaceContainerHigh = SurfaceRaised,
    surfaceContainerHighest = SurfaceHover,
    outline = BorderStrong,
    outlineVariant = Border,
    error = Danger,
    onError = OnInk,
)

private val DriftShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** A switch that is lit in the soft accent when on and a quiet raised track when off. */
@Composable
fun driftSwitchColors(): SwitchColors =
    SwitchDefaults.colors(
        checkedThumbColor = OnInk,
        checkedTrackColor = DriftTheme.colors.accent,
        checkedBorderColor = Color.Transparent,
        uncheckedThumbColor = TextMuted,
        uncheckedTrackColor = SurfaceHover,
        uncheckedBorderColor = BorderStrong,
    )

/** A slider drawn in the soft accent over a quiet raised track. */
@Composable
fun driftSliderColors(): SliderColors =
    SliderDefaults.colors(
        thumbColor = DriftTheme.colors.accent,
        activeTrackColor = DriftTheme.colors.accent,
        inactiveTrackColor = SurfaceHover,
    )

@Composable
fun DriftAppTheme(
    accent: State<Color> = remember { mutableStateOf(SoftAccent) },
    content: @Composable () -> Unit,
) {
    val driftColors = remember(accent) { DriftColors(accentState = accent) }
    CompositionLocalProvider(LocalDriftColors provides driftColors) {
        MaterialTheme(
            colorScheme = DriftColorScheme,
            typography = DriftTypography,
            shapes = DriftShapes,
        ) {
            // Without a Surface ancestor, text defaults to black on the dark canvas.
            CompositionLocalProvider(LocalContentColor provides DriftColorScheme.onSurface, content = content)
        }
    }
}
