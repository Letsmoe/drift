package dev.letsmoe.drift.ui.screens.releases

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.NewRelease
import dev.letsmoe.drift.releases.releaseSubtitle
import dev.letsmoe.drift.ui.components.Cover
import dev.letsmoe.drift.ui.components.MediaCardSize
import dev.letsmoe.drift.ui.components.pressScale
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.theme.Canvas
import dev.letsmoe.drift.ui.theme.DriftTheme

private const val DOT_IN_MS = 260
private const val DOT_OUT_MS = 200
private val CardDotSize = 12.dp
private val RowDotSize = 10.dp
private val RowCoverSize = 56.dp

/**
 * The small accent dot on a release nobody has looked at. It pops in with the release and shrinks
 * away when the release is seen, so a tap visibly "uses it up".
 */
@Composable
fun UnseenDot(isVisible: Boolean, size: Dp, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = isVisible,
        modifier = modifier,
        enter = scaleIn(tween(DOT_IN_MS, easing = EmphasizedEasing)) + fadeIn(tween(DOT_IN_MS)),
        exit = scaleOut(tween(DOT_OUT_MS, easing = EmphasizedEasing)) + fadeOut(tween(DOT_OUT_MS)),
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .background(DriftTheme.colors.accent, CircleShape)
                .border(2.dp, Canvas, CircleShape),
        )
    }
}

/** A release as a card: cover with the unseen dot on its corner, the title and who made it. */
@Composable
fun ReleaseCard(
    release: NewRelease,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = MediaCardSize,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .width(size)
            .pressScale(interactionSource)
            .clip(RoundedCornerShape(12.dp))
            .clickable(interactionSource = interactionSource, indication = LocalIndication.current, onClick = onClick),
    ) {
        Box {
            Cover(thumbnails = release.thumbnails, size = size, shape = RoundedCornerShape(10.dp))
            UnseenDot(
                isVisible = !release.seen,
                size = CardDotSize,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            )
        }
        Text(
            text = release.title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(size).padding(top = 8.dp),
        )
        Text(
            text = releaseSubtitle(release),
            style = MaterialTheme.typography.bodySmall,
            color = DriftTheme.colors.textDim,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(size),
        )
    }
}

/** A release as a list row, for the releases page. */
@Composable
fun ReleaseRow(release: NewRelease, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .pressScale(interactionSource)
            .clickable(interactionSource = interactionSource, indication = LocalIndication.current, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Cover(thumbnails = release.thumbnails, size = RowCoverSize)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = release.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = releaseSubtitle(release),
                style = MaterialTheme.typography.bodySmall,
                color = DriftTheme.colors.textDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        UnseenDot(isVisible = !release.seen, size = RowDotSize)
    }
}
