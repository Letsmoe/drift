package dev.letsmoe.drift.ui.screens.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.ui.components.SectionHeader
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.screens.era.EraChip
import dev.letsmoe.drift.ui.theme.DriftTheme
import dev.letsmoe.drift.vibe.VibeExamples

/** "Make a mix: <phrase>": opens the vibe mix of a typed or searched mood. */
@Composable
internal fun VibeSearchRow(phrase: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .pressScaleClickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            DriftIcons.Sparkle.outline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = "Make a mix: ${phrase.trim()}",
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Example moods for an empty search: tap one to open its mix. They rise in one after another. */
fun LazyListScope.vibeExamples(onPick: (String) -> Unit) {
    item(key = "vibe-examples") {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            SectionHeader(title = "Make a mix from a mood")
            Text(
                text = "Describe a mood and get a mix from your taste and YouTube Music.",
                style = MaterialTheme.typography.bodyMedium,
                color = DriftTheme.colors.textMuted,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            FlowRow(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for ((index, example) in VibeExamples.withIndex()) {
                    EraChip(label = example, isSelected = false, onClick = { onPick(example) }, enterIndex = index)
                }
            }
        }
    }
}
