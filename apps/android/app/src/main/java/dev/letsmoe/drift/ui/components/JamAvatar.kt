package dev.letsmoe.drift.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.letsmoe.drift.core.model.QueueEntry
import dev.letsmoe.drift.jam.avatarHue
import dev.letsmoe.drift.jam.avatarInitial

private const val AVATAR_SATURATION = 0.42f
private const val AVATAR_VALUE = 0.58f
private const val OFFLINE_ALPHA = 0.4f
private const val POP_IN_START_SCALE = 0.6f
private const val INITIAL_TEXT_PER_SIZE = 0.46f

/** A person in a jam: their initial on a colour that stays the same for the same name. */
@Composable
fun JamAvatar(name: String, size: Dp, modifier: Modifier = Modifier, isOnline: Boolean = true) {
    val background = remember(name) { Color.hsv(avatarHue(name), AVATAR_SATURATION, AVATAR_VALUE) }
    val textSize: TextUnit = (size.value * INITIAL_TEXT_PER_SIZE).sp
    var fade = Modifier.alpha(1f)
    if (!isOnline) {
        fade = Modifier.alpha(OFFLINE_ALPHA)
    }
    Box(
        modifier = modifier.then(fade).size(size).clip(CircleShape).background(background),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = avatarInitial(name),
            color = Color.White,
            fontSize = textSize,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** The avatar of whoever added a queue entry, or nothing for the queue owner's own songs. */
@Composable
fun AddedByAvatar(entry: QueueEntry, modifier: Modifier = Modifier) {
    if (entry.addedBy.isEmpty()) {
        return
    }
    JamAvatar(name = entry.addedBy, size = 24.dp, modifier = modifier)
}

/** Grows and fades in with a small bounce the first time it is composed, for people joining a jam. */
fun Modifier.popIn(): Modifier = composed {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow))
    }
    graphicsLayer {
        val scale = POP_IN_START_SCALE + (1f - POP_IN_START_SCALE) * progress.value
        scaleX = scale
        scaleY = scale
        alpha = progress.value.coerceIn(0f, 1f)
    }
}
