package dev.letsmoe.drift.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing

private const val BADGE_DURATION_MS = 240
private const val BADGE_BACKGROUND_ALPHA = 0.16f
private const val BADGE_ENTER_SCALE = 0.8f

/** A small "Smart" pill for tracks the smart downloads keep offline; it grows in when [visible] turns true. */
@Composable
fun SmartBadge(visible: Boolean, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(tween(BADGE_DURATION_MS)) +
            scaleIn(tween(BADGE_DURATION_MS, easing = EmphasizedEasing), initialScale = BADGE_ENTER_SCALE),
        exit = fadeOut(tween(BADGE_DURATION_MS)) +
            scaleOut(tween(BADGE_DURATION_MS, easing = EmphasizedEasing), targetScale = BADGE_ENTER_SCALE),
    ) {
        Text(
            text = "Smart",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clip(RoundedCornerShape(percent = 50))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = BADGE_BACKGROUND_ALPHA))
                .padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}
