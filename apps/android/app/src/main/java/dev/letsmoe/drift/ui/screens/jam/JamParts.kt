package dev.letsmoe.drift.ui.screens.jam

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.JamMember
import dev.letsmoe.drift.jam.ConnectionLabel
import dev.letsmoe.drift.jam.ConnectionTone
import dev.letsmoe.drift.jam.JamQueueRow
import dev.letsmoe.drift.jam.syncSummary
import dev.letsmoe.drift.ui.components.Cover
import dev.letsmoe.drift.ui.components.JamAvatar
import dev.letsmoe.drift.ui.components.popIn
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.theme.Danger
import dev.letsmoe.drift.ui.theme.DriftTheme

private const val ARRIVE_MS = 320
private const val TONE_COLOR_MS = 300
private const val LABEL_IN_MS = 240
private const val LABEL_OUT_MS = 120
private const val PULSE_MS = 900
private const val PULSE_LOW_ALPHA = 0.35f
private const val CURRENT_TINT_ALPHA = 0.12f
private val WaitingColor = Color(0xFFFBBF24)

/**
 * List items that appear or move: they fade in with the page easing and glide to their place with
 * the same critically damped spring the queue uses, so a guest or a song arrives instead of popping up.
 */
internal fun Modifier.arriving(scope: LazyItemScope): Modifier =
    with(scope) {
        this@arriving.animateItem(
            fadeInSpec = tween(ARRIVE_MS, easing = EmphasizedEasing),
            placementSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMedium,
                visibilityThreshold = IntOffset.VisibilityThreshold,
            ),
            fadeOutSpec = tween(LABEL_OUT_MS),
        )
    }

/** A section title inside the jam screens. */
@Composable
internal fun JamSectionTitle(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp),
    )
}

/** The guest's connection: a dot that changes colour with the state, and a line that slides to the next one. */
@Composable
internal fun ConnectionBanner(label: ConnectionLabel, modifier: Modifier = Modifier) {
    val dotColor by animateColorAsState(
        targetValue = toneColor(label.tone),
        animationSpec = tween(TONE_COLOR_MS, easing = EmphasizedEasing),
        label = "jamTone",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(DriftTheme.colors.surfaceRaised)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PulsingDot(color = dotColor, isPulsing = label.tone == ConnectionTone.Waiting)
        AnimatedContent(
            targetState = label,
            contentKey = { current -> current.title },
            transitionSpec = {
                (fadeIn(tween(LABEL_IN_MS, easing = EmphasizedEasing)) + slideInVertically { height -> height / 3 }) togetherWith
                    (fadeOut(tween(LABEL_OUT_MS)) + slideOutVertically { height -> -height / 3 })
            },
            label = "jamConnectionLabel",
        ) { current ->
            Column {
                Text(current.title, style = MaterialTheme.typography.bodyLarge)
                if (current.detail.isNotEmpty()) {
                    Text(current.detail, style = MaterialTheme.typography.bodySmall, color = DriftTheme.colors.textDim)
                }
            }
        }
    }
}

@Composable
private fun PulsingDot(color: Color, isPulsing: Boolean) {
    val transition = rememberInfiniteTransition(label = "jamPulse")
    val pulse by transition.animateFloat(
        initialValue = 1f,
        targetValue = PULSE_LOW_ALPHA,
        animationSpec = infiniteRepeatable(tween(PULSE_MS, easing = EmphasizedEasing), RepeatMode.Reverse),
        label = "jamPulseAlpha",
    )
    var dotAlpha = 1f
    if (isPulsing) {
        dotAlpha = pulse
    }
    Box(modifier = Modifier.size(12.dp).alpha(dotAlpha).clip(CircleShape).background(color))
}

@Composable
private fun toneColor(tone: ConnectionTone): Color =
    when (tone) {
        ConnectionTone.Good -> MaterialTheme.colorScheme.primary
        ConnectionTone.Waiting -> WaitingColor
        ConnectionTone.Bad -> Danger
    }

/** One song of the shared queue: its cover, title, artist and who added it. */
@Composable
internal fun JamQueueRowView(row: JamQueueRow, modifier: Modifier = Modifier) {
    var tint = Modifier.background(Color.Transparent)
    var titleColor = MaterialTheme.colorScheme.onSurface
    if (row.isCurrent) {
        tint = Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = CURRENT_TINT_ALPHA), RoundedCornerShape(12.dp))
        titleColor = MaterialTheme.colorScheme.primary
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .then(tint)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Cover(row.track.thumbnails, size = 44.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(row.track.title, style = MaterialTheme.typography.bodyLarge, color = titleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = row.track.artistNames,
                style = MaterialTheme.typography.bodySmall,
                color = DriftTheme.colors.textDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Crossfade(targetState = row.isPending, animationSpec = tween(LABEL_IN_MS), label = "jamRowTrailing") { isPending ->
            if (isPending) {
                WaitingTag()
            } else {
                JamAvatar(name = row.addedBy, size = 28.dp, modifier = Modifier.popIn())
            }
        }
    }
}

// An add the host has not confirmed yet; it is kept and sent when the connection is back.
@Composable
private fun WaitingTag() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(DriftIcons.Clock.outline, contentDescription = null, tint = DriftTheme.colors.textDim, modifier = Modifier.size(16.dp))
        Text("Waiting", style = MaterialTheme.typography.labelSmall, color = DriftTheme.colors.textDim)
    }
}

/** A person in the jam: avatar, name, and whether they are connected right now. */
@Composable
internal fun JamMemberRow(member: JamMember, isSelf: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        JamAvatar(name = member.name, size = 40.dp, isOnline = member.online, modifier = Modifier.popIn())
        Column(modifier = Modifier.weight(1f)) {
            Text(memberTitle(member, isSelf), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(memberDetail(member), style = MaterialTheme.typography.bodySmall, color = DriftTheme.colors.textDim)
        }
        if (member.sync != null) {
            SyncDot(sync = member.sync)
        }
    }
}

private fun memberTitle(member: JamMember, isSelf: Boolean): String {
    if (isSelf) {
        return "${member.name} (you)"
    }
    return member.name
}

private fun memberDetail(member: JamMember): String {
    if (member.host) {
        return "Host"
    }
    if (!member.online) {
        return "Offline for now"
    }
    if (member.sync != null) {
        return syncSummary(member.sync)
    }
    return "Connected"
}
