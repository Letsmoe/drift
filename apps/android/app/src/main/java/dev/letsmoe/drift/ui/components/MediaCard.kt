package dev.letsmoe.drift.ui.components

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.unavailable.isUnavailableIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.Item
import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.Shelf
import dev.letsmoe.drift.core.model.Thumbnail
import dev.letsmoe.drift.ui.theme.DriftTheme

val MediaCardSize = 160.dp

/**
 * A square cover with a title and subtitle underneath; the cover is a circle for artists.
 * [onLongClick] adds a long-press with haptic feedback. A card for a song YouTube will not play
 * here ([isUnavailable]) is dimmed and marked.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaCard(
    title: String,
    subtitle: String,
    thumbnails: List<Thumbnail>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    circle: Boolean = false,
    size: Dp = MediaCardSize,
    onLongClick: (() -> Unit)? = null,
    isUnavailable: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    Column(
        modifier = modifier
            .width(size)
            .dimmed(isUnavailable)
            .pressScale(interactionSource)
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick,
                onLongClick = onLongClick?.let { longClick ->
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        longClick()
                    }
                },
            ),
    ) {
        Cover(thumbnails = thumbnails, size = size, circle = circle, shape = RoundedCornerShape(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (circle) TextAlign.Center else TextAlign.Start,
            modifier = Modifier
                .width(size)
                .padding(top = 8.dp),
        )
        if (isUnavailable) {
            UnavailableMark(modifier = Modifier.padding(top = 2.dp).size(14.dp))
        }
        if (subtitle.isNotEmpty()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = DriftTheme.colors.textDim,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = if (circle) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.width(size),
            )
        }
    }
}

/** A card for a shelf [Item]; artists get a circle. */
@Composable
fun MediaCard(item: Item, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = MediaCardSize) {
    val unavailableVideoIds by LocalAppContainer.current.unavailableState.videoIds.collectAsStateWithLifecycle()
    MediaCard(
        isUnavailable = item.isUnavailableIn(unavailableVideoIds),
        title = item.title,
        subtitle = item.subtitle,
        thumbnails = item.thumbnails,
        onClick = onClick,
        modifier = modifier,
        circle = item.kind == ItemKind.Artist,
        size = size,
    )
}

/** A titled, horizontally scrolling row; fill it with [content] (`items(...) { MediaCard(...) }`). */
@Composable
fun ShelfRow(
    title: String,
    modifier: Modifier = Modifier,
    titleLeadingContent: (@Composable () -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    Column(modifier = modifier) {
        SectionHeader(title = title, leadingContent = titleLeadingContent)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

/** A shelf of cards for a [Shelf]; the caller decides what tapping an item does. */
@Composable
fun ShelfRow(shelf: Shelf, onItemClick: (Item) -> Unit, modifier: Modifier = Modifier) {
    ShelfRow(title = shelf.title, modifier = modifier) {
        items(shelf.items, key = null) { item ->
            MediaCard(item = item, onClick = { onItemClick(item) })
        }
    }
}
