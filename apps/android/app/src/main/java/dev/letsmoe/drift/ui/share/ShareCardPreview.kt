package dev.letsmoe.drift.ui.share

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.share.CardFormat
import dev.letsmoe.drift.share.lineReveal
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.theme.DriftTheme
import kotlin.math.abs
import kotlinx.coroutines.launch

private const val DESIGN_WIDTH = 1080f
private const val SHAPE_CHANGE_MS = 380
private const val NEIGHBOUR_SCALE = 0.86f
private const val NEIGHBOUR_ALPHA = 0.5f
private const val PEEK_WIDTH_FRACTION = 0.74f
private val cardCornerRadius = 20.dp
private val pageSpacing = 14.dp

/**
 * The card in every style side by side: swiping moves to the next style, with the neighbours
 * peeking in smaller. The card changes its shape smoothly between story and square.
 */
@Composable
internal fun CardPreview(
    pagerState: PagerState,
    spec: ShareCardSpec,
    format: CardFormat,
    reveal: () -> Float,
    modifier: Modifier = Modifier,
) {
    val aspect by animateFloatAsState(
        targetValue = format.width.toFloat() / format.height,
        animationSpec = tween(SHAPE_CHANGE_MS, easing = EmphasizedEasing),
        label = "cardAspect",
    )
    BoxWithConstraints(modifier = modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        val cardWidth = minOf(maxWidth * PEEK_WIDTH_FRACTION, maxHeight * aspect)
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = (maxWidth - cardWidth) / 2),
            pageSpacing = pageSpacing,
            verticalAlignment = Alignment.CenterVertically,
        ) { page ->
            CardCanvas(
                spec = spec.copy(style = ShareCardStyle.entries[page]),
                aspect = aspect,
                reveal = reveal,
                modifier = Modifier
                    .width(cardWidth)
                    .graphicsLayer {
                        val distance = abs(pagerState.currentPage - page + pagerState.currentPageOffsetFraction)
                        val closeness = 1f - distance.coerceIn(0f, 1f)
                        val scale = NEIGHBOUR_SCALE + (1f - NEIGHBOUR_SCALE) * closeness
                        scaleX = scale
                        scaleY = scale
                        alpha = NEIGHBOUR_ALPHA + (1f - NEIGHBOUR_ALPHA) * closeness
                    },
            )
        }
    }
}

// Draws the card in its 1080 pixel design space, scaled down to the width it was given.
@Composable
private fun CardCanvas(spec: ShareCardSpec, aspect: Float, reveal: () -> Float, modifier: Modifier = Modifier) {
    val fontFamilyResolver = LocalFontFamilyResolver.current
    val measurer = remember(fontFamilyResolver) { cardTextMeasurer(fontFamilyResolver) }
    val designHeight = DESIGN_WIDTH / aspect
    val layout = remember(spec, designHeight) { layoutShareCard(measurer, spec, designHeight) }
    Canvas(
        modifier = modifier
            .aspectRatio(aspect)
            .clip(RoundedCornerShape(cardCornerRadius)),
    ) {
        val lineCount = spec.lines.size
        val lineAlphas = List(lineCount) { index -> lineReveal(index, lineCount, reveal()) }
        scale(scale = size.width / DESIGN_WIDTH, pivot = Offset.Zero) {
            drawShareCard(layout, spec, lineAlphas)
        }
    }
}

/** The name of the current style with a dot per style on the left and the story or square switch on the right. */
@Composable
internal fun PreviewControls(pagerState: PagerState, format: CardFormat, onFormatChange: (CardFormat) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        StyleIndicator(pagerState)
        FormatSwitch(format = format, onChange = onFormatChange)
    }
}

@Composable
private fun StyleIndicator(pagerState: PagerState) {
    val scope = rememberCoroutineScope()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            for (index in ShareCardStyle.entries.indices) {
                StyleDot(
                    isSelected = pagerState.currentPage == index,
                    onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                )
            }
        }
        Text(
            text = ShareCardStyle.entries[pagerState.currentPage].label,
            style = MaterialTheme.typography.labelLarge,
            color = DriftTheme.colors.textMuted,
        )
    }
}

@Composable
private fun StyleDot(isSelected: Boolean, onClick: () -> Unit) {
    val dotWidth by animateDpAsState(
        targetValue = dotWidthFor(isSelected),
        animationSpec = tween(SHAPE_CHANGE_MS / 2, easing = EmphasizedEasing),
        label = "styleDotWidth",
    )
    val color by animateColorAsState(
        targetValue = dotColorFor(isSelected),
        animationSpec = tween(SHAPE_CHANGE_MS / 2),
        label = "styleDotColor",
    )
    Box(
        modifier = Modifier
            .pressScaleClickable(onClick = onClick)
            .padding(vertical = 8.dp)
            .width(dotWidth)
            .height(8.dp)
            .clip(CircleShape)
            .background(color),
    )
}

private fun dotWidthFor(isSelected: Boolean): Dp {
    if (isSelected) {
        return 20.dp
    }
    return 8.dp
}

@Composable
private fun dotColorFor(isSelected: Boolean): Color {
    if (isSelected) {
        return MaterialTheme.colorScheme.primary
    }
    return DriftTheme.colors.textDim
}

@Composable
private fun FormatSwitch(format: CardFormat, onChange: (CardFormat) -> Unit) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(DriftTheme.colors.surfaceRaised)
            .padding(3.dp),
    ) {
        FormatOption(label = "9:16", isSelected = format == CardFormat.Story, onClick = { onChange(CardFormat.Story) })
        FormatOption(label = "1:1", isSelected = format == CardFormat.Square, onClick = { onChange(CardFormat.Square) })
    }
}

@Composable
private fun FormatOption(label: String, isSelected: Boolean, onClick: () -> Unit) {
    val background by animateColorAsState(
        targetValue = optionBackground(isSelected),
        animationSpec = tween(SHAPE_CHANGE_MS / 2),
        label = "formatOptionBackground",
    )
    val textColor by animateColorAsState(
        targetValue = optionTextColor(isSelected),
        animationSpec = tween(SHAPE_CHANGE_MS / 2),
        label = "formatOptionText",
    )
    Box(
        modifier = Modifier
            .pressScaleClickable(onClick = onClick)
            .clip(CircleShape)
            .background(background)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = label, style = MaterialTheme.typography.labelLarge, color = textColor)
    }
}

@Composable
private fun optionBackground(isSelected: Boolean): Color {
    if (isSelected) {
        return MaterialTheme.colorScheme.primary
    }
    return Color.Transparent
}

@Composable
private fun optionTextColor(isSelected: Boolean): Color {
    if (isSelected) {
        return MaterialTheme.colorScheme.onPrimary
    }
    return DriftTheme.colors.textMuted
}
