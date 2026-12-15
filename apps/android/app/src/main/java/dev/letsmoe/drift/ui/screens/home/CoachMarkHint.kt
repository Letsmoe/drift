package dev.letsmoe.drift.ui.screens.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.home.CoachMark
import dev.letsmoe.drift.home.nextCoachMark
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.theme.DriftTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

private const val SHOW_DELAY_MS = 1_400L
private const val VISIBLE_MS = 7_000L
private val HintShape = RoundedCornerShape(16.dp)

/** The hint on screen now, if any, and how to send it away early. */
class ActiveCoachMark(private val current: State<CoachMark?>, val dismiss: () -> Unit) {
    val mark: CoachMark?
        get() = current.value
}

/**
 * Shows at most one first-time hint per visit to Home, a moment after it opens: the first one in
 * order that was never shown and whose target is in [available]. It is stored as seen the moment
 * it appears, so it never comes back, and it leaves by itself after a few seconds.
 */
@Composable
fun rememberActiveCoachMark(available: Set<CoachMark>): ActiveCoachMark {
    val settings = LocalAppContainer.current.settings
    val seenIds = settings.seenCoachMarks.collectAsStateWithLifecycle()
    val currentAvailable = rememberUpdatedState(available)
    var active by remember { mutableStateOf<CoachMark?>(null) }
    LaunchedEffect(Unit) {
        delay(SHOW_DELAY_MS)
        val mark = snapshotFlow { nextCoachMark(seenIds.value, currentAvailable.value) }.filterNotNull().first()
        settings.markCoachMarkSeen(mark.id)
        active = mark
        delay(VISIBLE_MS)
        active = null
    }
    val current = rememberUpdatedState(active)
    return remember { ActiveCoachMark(current, dismiss = { active = null }) }
}

/**
 * A one-line hint that pops in near what it explains and goes away when tapped. [origin] is the
 * corner it grows out of, so it looks attached to its target.
 */
@Composable
fun CoachMarkHint(
    text: String,
    isVisible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    origin: TransformOrigin = TransformOrigin.Center,
) {
    AnimatedVisibility(
        visible = isVisible,
        modifier = modifier,
        enter = fadeIn(tween(220)) +
            scaleIn(spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow), initialScale = 0.8f, transformOrigin = origin) +
            slideInVertically(spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)) { fullHeight -> -fullHeight / 4 },
        exit = fadeOut(tween(160)) +
            scaleOut(tween(160), targetScale = 0.9f, transformOrigin = origin) +
            slideOutVertically(tween(160)) { fullHeight -> -fullHeight / 6 },
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(HintShape)
                .pressScaleClickable(onClick = onDismiss)
                .background(DriftTheme.colors.surfaceHover)
                .border(width = 1.dp, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), shape = HintShape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = DriftIcons.Sparkle.filled,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Text(text = text, style = MaterialTheme.typography.bodySmall)
        }
    }
}
