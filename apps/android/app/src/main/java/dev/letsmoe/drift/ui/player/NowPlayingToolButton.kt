package dev.letsmoe.drift.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.icons.DriftIcon
import kotlinx.coroutines.flow.filter

private const val ACTIVE_BACKGROUND_ALPHA = 0.16f
private const val ACTIVE_ICON_SCALE = 1.08f
private val ToolTouchSize = 48.dp
private val ToolIconSize = 24.dp
private val BadgeSize = 7.dp
private val BadgeOffset = 9.dp
private val TooltipSpacing = 6.dp

/**
 * One icon-only tool of Now Playing. While [isActive] its icon turns filled and accent colored on a
 * tinted disc; [showsBadge] adds a small dot for a state the icon alone cannot show (a running sleep
 * timer). A long press shows [tooltip] in a bubble above the button, with a haptic tick.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingToolButton(
    icon: DriftIcon,
    isActive: Boolean,
    contentDescription: String,
    tooltip: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showsBadge: Boolean = false,
) {
    val tooltipState = rememberTooltipState()
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(tooltipState) {
        snapshotFlow { tooltipState.isVisible }
            .filter { isVisible -> isVisible }
            .collect { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
    }
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
            positioning = TooltipAnchorPosition.Above,
            spacingBetweenTooltipAndAnchor = TooltipSpacing,
        ),
        tooltip = { PlainTooltip { Text(tooltip) } },
        state = tooltipState,
        modifier = modifier,
    ) {
        ToolFace(icon, isActive, contentDescription, onClick, showsBadge)
    }
}

@Composable
private fun ToolFace(
    icon: DriftIcon,
    isActive: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    showsBadge: Boolean,
) {
    val accent = MaterialTheme.colorScheme.primary
    var backgroundTarget = Color.Transparent
    var contentTarget = MaterialTheme.colorScheme.onSurface
    var iconScaleTarget = 1f
    if (isActive) {
        backgroundTarget = accent.copy(alpha = ACTIVE_BACKGROUND_ALPHA)
        contentTarget = accent
        iconScaleTarget = ACTIVE_ICON_SCALE
    }
    val backgroundColor by animateColorAsState(backgroundTarget, label = "toolBackground")
    val contentColor by animateColorAsState(contentTarget, label = "toolContent")
    val iconScale by animateFloatAsState(
        targetValue = iconScaleTarget,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "toolIconScale",
    )
    Box(
        modifier = Modifier
            .size(ToolTouchSize)
            .clip(CircleShape)
            .pressScaleClickable(onClick = onClick)
            .background(backgroundColor)
            .semantics {
                role = Role.Button
                this.contentDescription = contentDescription
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon.select(isActive),
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier
                .size(ToolIconSize)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                },
        )
        ToolBadge(isVisible = showsBadge)
    }
}

/** A small dot at the icon's top right that pops in and out with a spring. */
@Composable
private fun BoxScope.ToolBadge(isVisible: Boolean) {
    var scaleTarget = 0f
    if (isVisible) {
        scaleTarget = 1f
    }
    val scale by animateFloatAsState(
        targetValue = scaleTarget,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "toolBadge",
    )
    if (scale <= 0.01f) {
        return
    }
    Box(
        modifier = Modifier
            .align(Alignment.Center)
            .graphicsLayer {
                translationX = BadgeOffset.toPx()
                translationY = -BadgeOffset.toPx()
                scaleX = scale
                scaleY = scale
            }
            .size(BadgeSize)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary),
    )
}
