package dev.letsmoe.drift.ui.share

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import dev.letsmoe.drift.share.CardFormat
import dev.letsmoe.drift.share.formatForBox
import dev.letsmoe.drift.share.lyricFontSize
import dev.letsmoe.drift.share.smallerFontSize

/** What a card shows: the style, the song, the chosen lyric lines (none for a cover-only card) and the cover. */
data class ShareCardSpec(
    val style: ShareCardStyle,
    val title: String,
    val artists: String,
    val lines: List<String>,
    val assets: ShareCardAssets,
)

internal class PlacedText(val layout: TextLayoutResult, val topLeft: Offset)

/** Where everything goes on a card, in pixels of its 1080 pixel wide design. */
internal class ShareCardLayout(
    val size: Size,
    val coverRect: Rect,
    val lyrics: List<PlacedText>,
    val title: PlacedText,
    val artists: PlacedText?,
    val wordmark: PlacedText,
)

private const val DESIGN_WIDTH = 1080f
private const val LINE_HEIGHT_FACTOR = 1.2f
private const val LYRIC_GAP_FACTOR = 0.3f
private const val MAX_SHRINK_STEPS = 10
private const val WORDMARK_TEXT = "Drift"
private const val WORDMARK_SIZE = 38
private const val WORDMARK_SPACING = 5f

private val designDensity = Density(1f)

/** Lays the card out for a box of [DESIGN_WIDTH] pixels by [designHeight]; its proportions pick the format. */
internal fun layoutShareCard(measurer: TextMeasurer, spec: ShareCardSpec, designHeight: Float): ShareCardLayout {
    val format = formatForBox(DESIGN_WIDTH, designHeight)
    val size = Size(DESIGN_WIDTH, designHeight)
    val builder = CardBuilder(measurer, spec, size)
    if (format == CardFormat.Story && spec.lines.isNotEmpty()) {
        return builder.storyWithLyrics()
    }
    if (format == CardFormat.Story) {
        return builder.storyCoverOnly()
    }
    if (spec.lines.isNotEmpty()) {
        return builder.squareWithLyrics()
    }
    return builder.squareCoverOnly()
}

private class CardBuilder(
    private val measurer: TextMeasurer,
    private val spec: ShareCardSpec,
    private val size: Size,
) {
    private val format = formatForBox(size.width, size.height)
    private val margin = if (format == CardFormat.Story) 96f else 80f
    private val contentWidth = size.width - 2 * margin

    fun storyWithLyrics(): ShareCardLayout {
        val coverSize = 520f
        val coverRect = Rect(Offset((size.width - coverSize) / 2, 120f), Size(coverSize, coverSize))
        val title = text(spec.title, 56, FontWeight.Bold, contentWidth, maxLines = 2)
        val artists = text(spec.artists, 42, FontWeight.Normal, contentWidth, maxLines = 1)
        // The title and artists sit above the wordmark, which takes the last 90 pixels.
        val footerTop = size.height - margin - 90f - title.size.height - 10f - artists.size.height
        val artistsTop = footerTop + title.size.height + 10f
        val zoneTop = coverRect.bottom + 80f
        val zoneBottom = footerTop - 60f
        return ShareCardLayout(
            size = size,
            coverRect = coverRect,
            lyrics = placeLyrics(margin, zoneTop, zoneBottom),
            title = PlacedText(title, Offset(margin, footerTop)),
            artists = optionalPlaced(artists, Offset(margin, artistsTop)),
            wordmark = wordmarkAtBottomRight(),
        )
    }

    fun storyCoverOnly(): ShareCardLayout {
        val coverSize = 760f
        val coverRect = Rect(Offset((size.width - coverSize) / 2, 360f), Size(coverSize, coverSize))
        return coverOnlyLayout(coverRect, textTop = coverRect.bottom + 90f, titleSize = 68, artistsSize = 48)
    }

    fun squareWithLyrics(): ShareCardLayout {
        val coverSize = 210f
        val coverRect = Rect(Offset(margin, margin), Size(coverSize, coverSize))
        val textLeft = coverRect.right + 40f
        val textWidth = size.width - margin - textLeft
        val title = text(spec.title, 46, FontWeight.Bold, textWidth, maxLines = 2)
        val artists = text(spec.artists, 36, FontWeight.Normal, textWidth, maxLines = 1)
        val blockHeight = title.size.height + 8f + artists.size.height
        val blockTop = coverRect.center.y - blockHeight / 2
        return ShareCardLayout(
            size = size,
            coverRect = coverRect,
            lyrics = placeLyrics(margin, coverRect.bottom + 60f, size.height - margin - 70f),
            title = PlacedText(title, Offset(textLeft, blockTop)),
            artists = optionalPlaced(artists, Offset(textLeft, blockTop + title.size.height + 8f)),
            wordmark = wordmarkAtBottomRight(),
        )
    }

    fun squareCoverOnly(): ShareCardLayout {
        val coverSize = 600f
        val coverRect = Rect(Offset((size.width - coverSize) / 2, 70f), Size(coverSize, coverSize))
        return coverOnlyLayout(coverRect, textTop = coverRect.bottom + 40f, titleSize = 54, artistsSize = 40)
    }

    private fun coverOnlyLayout(coverRect: Rect, textTop: Float, titleSize: Int, artistsSize: Int): ShareCardLayout {
        val title = text(spec.title, titleSize, FontWeight.Bold, contentWidth, TextAlign.Center, maxLines = 2)
        val artists = text(spec.artists, artistsSize, FontWeight.Normal, contentWidth, TextAlign.Center, maxLines = 1)
        val wordmark = text(WORDMARK_TEXT, WORDMARK_SIZE, FontWeight.SemiBold, contentWidth, TextAlign.Center, letterSpacing = WORDMARK_SPACING)
        return ShareCardLayout(
            size = size,
            coverRect = coverRect,
            lyrics = emptyList(),
            title = PlacedText(title, Offset(margin, textTop)),
            artists = optionalPlaced(artists, Offset(margin, textTop + title.size.height + 10f)),
            wordmark = PlacedText(wordmark, Offset(margin, size.height - margin * 0.7f - wordmark.size.height)),
        )
    }

    private fun optionalPlaced(layout: TextLayoutResult, topLeft: Offset): PlacedText? {
        if (spec.artists.isEmpty()) {
            return null
        }
        return PlacedText(layout, topLeft)
    }

    private fun wordmarkAtBottomRight(): PlacedText {
        val wordmark = text(WORDMARK_TEXT, WORDMARK_SIZE, FontWeight.SemiBold, contentWidth, letterSpacing = WORDMARK_SPACING)
        val left = size.width - margin - wordmark.size.width
        return PlacedText(wordmark, Offset(left, size.height - margin * 0.7f - wordmark.size.height))
    }

    // The lines are set as big as their length allows and shrink until they fit between [top] and [bottom].
    private fun placeLyrics(left: Float, top: Float, bottom: Float): List<PlacedText> {
        val room = bottom - top
        var fontSize = lyricFontSize(spec.lines, format)
        var layouts = measureLyrics(fontSize)
        var shrinkSteps = 0
        while (stackHeight(layouts, fontSize) > room && shrinkSteps < MAX_SHRINK_STEPS) {
            fontSize = smallerFontSize(fontSize)
            layouts = measureLyrics(fontSize)
            shrinkSteps += 1
        }
        val gap = fontSize * LYRIC_GAP_FACTOR
        var lineTop = top + (room - stackHeight(layouts, fontSize)).coerceAtLeast(0f) / 2
        return layouts.map { layout ->
            val placed = PlacedText(layout, Offset(left, lineTop))
            lineTop += layout.size.height + gap
            placed
        }
    }

    private fun measureLyrics(fontSize: Int): List<TextLayoutResult> =
        spec.lines.map { line -> text(line, fontSize, FontWeight.Bold, contentWidth) }

    private fun stackHeight(layouts: List<TextLayoutResult>, fontSize: Int): Float {
        val gaps = fontSize * LYRIC_GAP_FACTOR * (layouts.size - 1)
        return layouts.sumOf { layout -> layout.size.height.toDouble() }.toFloat() + gaps
    }

    private fun text(
        text: String,
        fontSize: Int,
        weight: FontWeight,
        width: Float,
        align: TextAlign = TextAlign.Start,
        maxLines: Int = Int.MAX_VALUE,
        letterSpacing: Float = 0f,
    ): TextLayoutResult {
        val style = TextStyle(
            fontSize = fontSize.sp,
            fontWeight = weight,
            textAlign = align,
            lineHeight = (fontSize * LINE_HEIGHT_FACTOR).sp,
            letterSpacing = letterSpacing.sp,
        )
        var minWidth = 0
        if (align == TextAlign.Center) {
            minWidth = width.toInt()
        }
        return measurer.measure(
            text = text,
            style = style,
            overflow = TextOverflow.Ellipsis,
            maxLines = maxLines,
            constraints = Constraints(minWidth = minWidth, maxWidth = width.toInt()),
            layoutDirection = LayoutDirection.Ltr,
            density = designDensity,
        )
    }
}
