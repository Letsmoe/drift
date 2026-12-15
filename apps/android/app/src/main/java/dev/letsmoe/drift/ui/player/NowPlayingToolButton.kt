package dev.letsmoe.drift.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.icons.DriftIcon

private const val ACTIVE_BACKGROUND_ALPHA = 0.16f
private const val ACTIVE_ICON_SCALE = 1.1f
private val ToolShape = RoundedCornerShape(14.dp)
private val ToolLabelSize = 10.sp

/**
 * One labelled tool of Now Playing: the icon over a small label. While [isActive] it turns accent
 * colored on a tinted background and the icon swells a little; [label] receives the color to draw with.
 */
@Composable
fun NowPlayingToolButton(
    icon: DriftIcon,
    isActive: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: @Composable (Color) -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    var backgroundTarget = Color.Transparent
    var contentTarget = MaterialTheme.colorScheme.onSurface
    if (isActive) {
        backgroundTarget = accent.copy(alpha = ACTIVE_BACKGROUND_ALPHA)
        contentTarget = accent
    }
    val backgroundColor by animateColorAsState(backgroundTarget, label = "toolBackground")
    val contentColor by animateColorAsState(contentTarget, label = "toolContent")
    var iconScaleTarget = 1f
    if (isActive) {
        iconScaleTarget = ACTIVE_ICON_SCALE
    }
    val iconScale by animateFloatAsState(
        targetValue = iconScaleTarget,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "toolIconScale",
    )
    Column(
        modifier = modifier
            .pressScaleClickable(onClick = onClick)
            .clip(ToolShape)
            .background(backgroundColor)
            .semantics {
                role = Role.Button
                this.contentDescription = contentDescription
            }
            .padding(horizontal = 2.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(
            imageVector = icon.select(isActive),
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                },
        )
        label(contentColor)
    }
}

/** The small text under a tool's icon. */
@Composable
fun NowPlayingToolLabel(text: String, color: Color, hasTabularNumbers: Boolean = false) {
    var style = MaterialTheme.typography.labelSmall.copy(fontSize = ToolLabelSize)
    if (hasTabularNumbers) {
        style = style.copy(fontFeatureSettings = "tnum")
    }
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
    )
}
