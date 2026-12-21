package dev.letsmoe.drift.ui.screens.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.Thumbnail
import dev.letsmoe.drift.core.model.bestFor
import dev.letsmoe.drift.ui.components.Cover
import dev.letsmoe.drift.ui.components.CoverShape
import dev.letsmoe.drift.ui.player.rememberCoverColor

private val TopBarHeight = 56.dp
private const val COVER_COLOR_REQUEST_PIXELS = 256

/**
 * The header of album, playlist, podcast and similar pages: the cover with a soft gradient from
 * the cover's color into the background, the [title] and [meta] lines. On a phone the cover is
 * large and centered with the text below; on a wide page (a tablet, or the pane beside the player)
 * that would fill the first screen, so the text sits beside the cover instead. Leaves room at the
 * top for the floating [DetailTopBar].
 *
 * @param cover replaces the cover image, e.g. for the Liked Songs tile or a cover mosaic.
 */
@Composable
fun DetailHeader(
    title: String,
    thumbnails: List<Thumbnail>,
    modifier: Modifier = Modifier,
    coverSize: Dp = 240.dp,
    gradientColor: Color? = null,
    cover: (@Composable () -> Unit)? = null,
    meta: @Composable ColumnScope.() -> Unit = {},
) {
    val coverUrl = thumbnails.bestFor(COVER_COLOR_REQUEST_PIXELS)?.url
    val extractedColor by rememberCoverColor(coverUrl)
    val topColor = gradientColor ?: extractedColor
    val shadowedCover: @Composable () -> Unit = {
        Column(modifier = Modifier.shadow(elevation = 24.dp, shape = CoverShape)) {
            if (cover != null) {
                cover()
            } else {
                Cover(thumbnails = thumbnails, size = coverSize)
            }
        }
    }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(topColor, Color.Transparent)))
            .statusBarsPadding()
            .padding(top = TopBarHeight, bottom = 8.dp),
    ) {
        if (maxWidth >= SideBySideMinWidth) {
            SideBySideHeader(title = title, cover = shadowedCover, meta = meta)
        } else {
            CenteredHeader(title = title, cover = shadowedCover, meta = meta)
        }
    }
}

private val SideBySideMinWidth = 600.dp

@Composable
private fun CenteredHeader(title: String, cover: @Composable () -> Unit, meta: @Composable ColumnScope.() -> Unit) {
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        cover()
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp),
        )
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = meta,
        )
    }
}

@Composable
private fun SideBySideHeader(title: String, cover: @Composable () -> Unit, meta: @Composable ColumnScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        cover()
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Column(modifier = Modifier.padding(top = 4.dp), content = meta)
        }
    }
}

/**
 * A row of round buttons (save, more) between the header and the Play / Shuffle pills: centered
 * under a centered header, and at the start under a side-by-side one.
 */
@Composable
fun DetailActionRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        var placement = Alignment.CenterHorizontally
        var rowPadding = Modifier.padding(0.dp)
        if (maxWidth >= SideBySideMinWidth) {
            placement = Alignment.Start
            rowPadding = Modifier.padding(horizontal = 12.dp)
        }
        Row(
            modifier = rowPadding.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, placement),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            content()
        }
    }
}
