package dev.letsmoe.drift.ui.screens.era

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.era.EraPalette
import dev.letsmoe.drift.era.readableInk
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing

private const val COLOR_MS = 650
private const val LABEL_MS = 260

/**
 * The big button that starts the radio, in the chosen decade's accent colour. The words slide when
 * the choice changes, and a spinner takes the icon's place while the songs are being found.
 */
@Composable
fun EraPlayButton(
    label: String,
    palette: EraPalette,
    isStarting: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent by animateColorAsState(eraColor(palette.accent), tween(COLOR_MS, easing = EmphasizedEasing), label = "playAccent")
    val ink by animateColorAsState(eraColor(readableInk(palette.accent)), tween(COLOR_MS, easing = EmphasizedEasing), label = "playInk")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
            .pulsing(isStarting)
            .shadow(14.dp, CircleShape, ambientColor = accent, spotColor = accent)
            .clip(CircleShape)
            .pressScaleClickable(onClick = onClick)
            .background(accent),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayLeadingIcon(isStarting = isStarting, ink = ink)
        AnimatedContent(
            targetState = label,
            transitionSpec = {
                (slideInVertically(tween(LABEL_MS, easing = EmphasizedEasing)) { height -> height / 2 } + fadeIn(tween(LABEL_MS)))
                    .togetherWith(slideOutVertically(tween(LABEL_MS, easing = EmphasizedEasing)) { height -> -height / 2 } + fadeOut(tween(LABEL_MS / 2)))
            },
            label = "playLabel",
        ) { shownLabel ->
            Text(
                text = shownLabel,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = ink,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun PlayLeadingIcon(isStarting: Boolean, ink: Color) {
    if (isStarting) {
        CircularProgressIndicator(color = ink, strokeWidth = 2.5.dp, modifier = Modifier.size(20.dp))
    } else {
        Icon(DriftIcons.Play.filled, contentDescription = null, tint = ink, modifier = Modifier.size(22.dp))
    }
    Spacer(modifier = Modifier.size(10.dp))
}
