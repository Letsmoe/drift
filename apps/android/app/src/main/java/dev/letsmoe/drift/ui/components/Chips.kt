package dev.letsmoe.drift.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.ui.theme.Canvas
import dev.letsmoe.drift.ui.theme.DriftTheme

private const val CHIP_PRESSED_SCALE = 0.94f
private const val CHIP_COLOR_MS = 200

/** A filter pill: raised when idle, inverted (light on dark) when selected. The cover accent is kept for playback state. */
@Composable
fun DriftChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    var background = DriftTheme.colors.surfaceRaised
    var textColor = MaterialTheme.colorScheme.onSurface
    if (isSelected) {
        background = MaterialTheme.colorScheme.onSurface
        textColor = Canvas
    }
    // The inversion eases in, so switching filters reads as one motion.
    val animatedBackground by animateColorAsState(background, tween(CHIP_COLOR_MS), label = "chipBackground")
    val animatedText by animateColorAsState(textColor, tween(CHIP_COLOR_MS), label = "chipText")
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = animatedText,
        maxLines = 1,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .pressScale(interactionSource, CHIP_PRESSED_SCALE)
            .clip(CircleShape)
            .background(animatedBackground)
            .clickable(interactionSource = interactionSource, indication = LocalIndication.current, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}
