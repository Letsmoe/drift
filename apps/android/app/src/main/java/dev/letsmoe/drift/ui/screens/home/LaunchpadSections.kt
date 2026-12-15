package dev.letsmoe.drift.ui.screens.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.home.HomeMood
import dev.letsmoe.drift.home.LaunchCard
import dev.letsmoe.drift.home.launchCardText
import dev.letsmoe.drift.ui.components.SectionHeader
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.vibe.VibeColors
import dev.letsmoe.drift.vibe.vibeColors
import dev.letsmoe.drift.vibe.vibeTitle
import kotlinx.coroutines.delay

private const val REVEAL_STAGGER_MS = 55L
private const val REVEAL_MAX_STAGGERED = 6
private val RevealSlide = 28.dp

private val ChipHeight = 40.dp
private val CardHeight = 124.dp
private val CardWidth = 208.dp
private val EmphasisedCardWidth = 268.dp
private val CardShape = RoundedCornerShape(20.dp)
private const val CHIP_TINT_ALPHA = 0.5f
private const val CARD_SCRIM_ALPHA = 0.2f
private const val GLYPH_BACKDROP_ALPHA = 0.18f
private const val EMPHASIS_PULSE_MILLIS = 1_800
private const val SPARKLE_PULSE_MILLIS = 1_600
private const val SPARKLE_MIN_SCALE = 0.85f
private const val SPARKLE_MAX_SCALE = 1.15f

/**
 * Slides a row item in from the right the first time it is shown, each one a beat after the one
 * before it. [revealed] outlives the lazy row, so items that scroll away and back do not play again.
 */
@Composable
private fun revealModifier(key: String, index: Int, revealed: MutableSet<String>): Modifier {
    val progress = remember { Animatable(if (key in revealed) 1f else 0f) }
    val slidePixels = with(LocalDensity.current) { RevealSlide.toPx() }
    LaunchedEffect(key) {
        if (progress.value < 1f) {
            delay(index.coerceAtMost(REVEAL_MAX_STAGGERED) * REVEAL_STAGGER_MS)
            progress.animateTo(1f, spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow))
        }
        revealed.add(key)
    }
    return Modifier.graphicsLayer {
        alpha = progress.value.coerceIn(0f, 1f)
        translationX = (1f - progress.value) * slidePixels
    }
}

/** A row of mood chips: the first asks for a mood in words, the others open a mix of that mood. */
@Composable
fun MoodChipsRow(
    moods: List<HomeMood>,
    onMood: (HomeMood) -> Unit,
    onDescribeMood: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val revealed = remember { mutableSetOf<String>() }
    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "describe") {
            DescribeMoodChip(onClick = onDescribeMood, modifier = revealModifier("describe", 0, revealed))
        }
        itemsIndexed(moods, key = { _, mood -> mood.phrase }) { index, mood ->
            MoodChip(
                mood = mood,
                onClick = { onMood(mood) },
                modifier = revealModifier(mood.phrase, index + 1, revealed).animateItem(),
            )
        }
    }
}

@Composable
private fun DescribeMoodChip(onClick: () -> Unit, modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "describeMoodSparkle")
    val scale by transition.animateFloat(
        initialValue = SPARKLE_MIN_SCALE,
        targetValue = SPARKLE_MAX_SCALE,
        animationSpec = infiniteRepeatable(tween(SPARKLE_PULSE_MILLIS, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "scale",
    )
    Row(
        modifier = modifier
            .height(ChipHeight)
            .pressScaleClickable(onClick = onClick)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = DriftIcons.Sparkle.filled,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(18.dp).graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        )
        Text(
            text = "Describe a mood",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onPrimary,
            maxLines = 1,
        )
    }
}

@Composable
private fun MoodChip(mood: HomeMood, onClick: () -> Unit, modifier: Modifier) {
    val colors = vibeColors(mood.themes, mood.phrase)
    val brush = Brush.horizontalGradient(
        listOf(colorOf(colors.top).copy(alpha = CHIP_TINT_ALPHA), colorOf(colors.bottom).copy(alpha = CHIP_TINT_ALPHA)),
    )
    Box(
        modifier = modifier
            .height(ChipHeight)
            .pressScaleClickable(onClick = onClick, pressedScale = 0.94f)
            .clip(CircleShape)
            .background(brush)
            .border(width = 1.dp, color = Color.White.copy(alpha = 0.1f), shape = CircleShape)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = vibeTitle(mood.phrase), style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

private fun colorOf(argb: Long): Color = Color(argb.toInt())

/** "Start something": one card per thing Home can start, each with its own small animation. */
@Composable
fun LaunchCardRow(
    cards: List<LaunchCard>,
    onCard: (LaunchCard) -> Unit,
    modifier: Modifier = Modifier,
    belowCards: @Composable () -> Unit = {},
) {
    val revealed = remember { mutableSetOf<String>() }
    Column(modifier = modifier) {
        SectionHeader(title = "Start something")
        LazyRow(
            state = rememberStartPinnedRowState(cards.firstOrNull()?.key),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(cards, key = { _, card -> card.key }) { index, card ->
                LaunchCardView(
                    card = card,
                    onClick = { onCard(card) },
                    modifier = revealModifier(card.key, index, revealed).animateItem(),
                )
            }
        }
        belowCards()
    }
}

@Composable
private fun LaunchCardView(card: LaunchCard, onClick: () -> Unit, modifier: Modifier) {
    val isEmphasised = card is LaunchCard.Recap && card.isEmphasised
    val colors = vibeColors(listOf(themeOf(card)), card.key)
    val text = launchCardText(card)
    var width: Dp = CardWidth
    if (isEmphasised) {
        width = EmphasisedCardWidth
    }
    Box(
        modifier = modifier
            .width(width)
            .height(CardHeight)
            .pressScaleClickable(onClick = onClick)
            .clip(CardShape)
            .background(cardBrush(colors))
            .background(Color.Black.copy(alpha = CARD_SCRIM_ALPHA))
            .emphasisBorder(isEmphasised),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                CardGlyph(card)
                if (text.action.isNotEmpty()) {
                    ActionPill(text.action)
                }
            }
            Column {
                Text(
                    text = text.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = text.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun themeOf(card: LaunchCard): String {
    return when (card) {
        is LaunchCard.RabbitHole -> "dream"
        LaunchCard.EraRadio -> "nostalgia"
        LaunchCard.StartJam, is LaunchCard.JoinJam, is LaunchCard.ActiveJam -> "party"
        is LaunchCard.Recap -> "sun"
    }
}

private fun cardBrush(colors: VibeColors): Brush =
    Brush.linearGradient(listOf(colorOf(colors.top), colorOf(colors.bottom)))

@Composable
private fun CardGlyph(card: LaunchCard) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = GLYPH_BACKDROP_ALPHA)),
        contentAlignment = Alignment.Center,
    ) {
        when (card) {
            is LaunchCard.RabbitHole -> RabbitHoleGlyph(color = Color.White)
            LaunchCard.EraRadio -> EraGlyph(color = Color.White)
            LaunchCard.StartJam, is LaunchCard.JoinJam, is LaunchCard.ActiveJam -> JamGlyph(color = Color.White)
            is LaunchCard.Recap -> RecapGlyph(color = Color.White)
        }
    }
}

@Composable
private fun ActionPill(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = Color.Black,
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.White)
            .padding(horizontal = 12.dp, vertical = 5.dp),
    )
}

/** A white border that breathes, for the card that leads the row today. */
@Composable
private fun Modifier.emphasisBorder(isEmphasised: Boolean): Modifier {
    if (!isEmphasised) {
        return this
    }
    val transition = rememberInfiniteTransition(label = "emphasisBorder")
    val alpha by transition.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.7f,
        animationSpec = infiniteRepeatable(tween(EMPHASIS_PULSE_MILLIS, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "alpha",
    )
    return this.border(width = 1.5.dp, color = Color.White.copy(alpha = alpha), shape = CardShape)
}
