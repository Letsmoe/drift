package dev.letsmoe.drift.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.Thumbnail
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.theme.Canvas

private val BadgeSize = 20.dp
private const val BADGE_ICON_FRACTION = 0.6f
private val BadgeOverhang = 4.dp

/** A small accent circle with a sparkle, the mark of a smart playlist. */
@Composable
fun SparkleBadge(modifier: Modifier = Modifier, size: Dp = BadgeSize) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .border(width = 2.dp, color = Canvas, shape = CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = DriftIcons.Sparkle.filled,
            contentDescription = "Smart playlist",
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(size * BADGE_ICON_FRACTION),
        )
    }
}

/** A cover with the [SparkleBadge] hanging off its bottom end corner. */
@Composable
fun SmartCover(thumbnails: List<Thumbnail>, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier = modifier) {
        Cover(thumbnails = thumbnails, size = size)
        SparkleBadge(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = BadgeOverhang, y = BadgeOverhang),
        )
    }
}
