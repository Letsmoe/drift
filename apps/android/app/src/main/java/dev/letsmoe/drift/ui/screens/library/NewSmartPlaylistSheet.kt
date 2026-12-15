package dev.letsmoe.drift.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.SmartPreset
import dev.letsmoe.drift.library.LibraryState
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.components.FloatingSheet
import dev.letsmoe.drift.ui.components.SheetDivider
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.components.rememberAppearProgress
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.openSmartPlaylist
import dev.letsmoe.drift.ui.navigation.openSmartPlaylistEditor
import dev.letsmoe.drift.ui.screens.smartplaylist.describeRules
import dev.letsmoe.drift.ui.showToastOnFailure
import dev.letsmoe.drift.ui.theme.DriftTheme
import kotlinx.coroutines.launch

private const val CUSTOM_CARD_INDEX = 4

/** The Library's "New smart playlist" row; opens [NewSmartPlaylistSheet]. */
@Composable
fun NewSmartPlaylistEntry(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = DriftIcons.Sparkle.filled,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text("New smart playlist", style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            Text(
                text = "Fills itself from rules",
                style = MaterialTheme.typography.bodySmall,
                color = DriftTheme.colors.textDim,
                maxLines = 1,
            )
        }
    }
}

/** Offers the built-in smart playlists as cards, and a card to write the rules yourself. */
@Composable
fun NewSmartPlaylistSheet(libraryState: LibraryState, onDismiss: () -> Unit) {
    val core = LocalAppContainer.current.core
    val scope = LocalAppContainer.current.applicationScope
    val navController = LocalNavController.current
    val context = LocalContext.current
    var presets by remember { mutableStateOf<List<SmartPreset>>(emptyList()) }
    LaunchedEffect(Unit) { presets = core.smartPlaylistPresets() }

    FloatingSheet(onDismiss = onDismiss) { dismiss ->
        Text(
            text = "New smart playlist",
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        Text(
            text = "Fills itself from rules and keeps up with what you play and like.",
            style = MaterialTheme.typography.bodySmall,
            color = DriftTheme.colors.textDim,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        SheetDivider()
        Column(
            modifier = Modifier
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            presets.forEachIndexed { index, preset ->
                PresetCard(
                    title = preset.name,
                    description = preset.description,
                    rules = describeRules(preset.rules),
                    appearIndex = index,
                    onClick = {
                        scope.launch {
                            showToastOnFailure(context) {
                                val created = libraryState.addSmartPreset(preset.id)
                                navController.openSmartPlaylist(created.id)
                            }
                        }
                        dismiss()
                    },
                )
            }
            PresetCard(
                title = "Your own rules",
                description = "Pick the conditions, the order and the length.",
                rules = "",
                appearIndex = CUSTOM_CARD_INDEX,
                onClick = {
                    navController.openSmartPlaylistEditor()
                    dismiss()
                },
            )
        }
    }
}

@Composable
private fun PresetCard(
    title: String,
    description: String,
    rules: String,
    appearIndex: Int,
    onClick: () -> Unit,
) {
    val appear = rememberAppearProgress(appearIndex)
    Row(
        modifier = Modifier
            .graphicsLayer {
                alpha = appear.value
                translationY = (1f - appear.value) * 24.dp.toPx()
            }
            .fillMaxWidth()
            .pressScaleClickable(onClick = onClick)
            .clip(RoundedCornerShape(16.dp))
            .background(DriftTheme.colors.surfaceRaised)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = DriftIcons.Sparkle.filled,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall, color = DriftTheme.colors.textMuted)
            if (rules.isNotEmpty()) {
                Text(
                    text = rules,
                    style = MaterialTheme.typography.labelSmall,
                    color = DriftTheme.colors.textDim,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}
