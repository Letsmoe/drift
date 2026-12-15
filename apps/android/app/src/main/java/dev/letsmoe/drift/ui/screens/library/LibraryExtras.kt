package dev.letsmoe.drift.ui.screens.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.importing.ImportState
import dev.letsmoe.drift.library.LibraryMoreEntry
import dev.letsmoe.drift.library.LibraryMoreKind
import dev.letsmoe.drift.library.libraryMoreEntries
import dev.letsmoe.drift.library.releasesBannerSubtitle
import dev.letsmoe.drift.library.showsImportStatus
import dev.letsmoe.drift.library.showsReleasesBanner
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.icons.DriftIcon
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.screens.importing.ImportLibraryEntry
import dev.letsmoe.drift.ui.screens.releases.UnseenDot
import dev.letsmoe.drift.ui.theme.DriftTheme

private val BannerShape = RoundedCornerShape(16.dp)
private const val BANNER_BACKGROUND_ALPHA = 0.14f
private val FloatSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
private val SizeSpring = spring<IntSize>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)

/**
 * What sits between the tiles and the playlists: a banner for unseen releases, the status of a running
 * import (so its progress is never out of sight) and the small row of rarely used entries.
 */
@Composable
fun LibraryExtras(
    unseenReleaseCount: Int,
    importState: ImportState,
    onOpenNewReleases: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenEraRadio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        AnimatedBanner(isVisible = showsReleasesBanner(unseenReleaseCount)) {
            ReleasesBanner(unseenReleaseCount = unseenReleaseCount, onClick = onOpenNewReleases)
        }
        AnimatedBanner(isVisible = showsImportStatus(importState)) {
            ImportStatusCard(importState = importState, onClick = onOpenImport)
        }
        MoreRow(
            entries = libraryMoreEntries(unseenReleaseCount, importState),
            onOpen = { kind ->
                when (kind) {
                    LibraryMoreKind.NewReleases -> onOpenNewReleases()
                    LibraryMoreKind.EraRadio -> onOpenEraRadio()
                    LibraryMoreKind.Import -> onOpenImport()
                }
            },
        )
    }
}

@Composable
private fun AnimatedBanner(isVisible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = isVisible,
        enter = expandVertically(SizeSpring) + fadeIn(FloatSpring),
        exit = shrinkVertically(SizeSpring) + fadeOut(FloatSpring),
    ) {
        content()
    }
}

@Composable
private fun ReleasesBanner(unseenReleaseCount: Int, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .pressScaleClickable(onClick = onClick)
            .clip(BannerShape)
            .background(accent.copy(alpha = BANNER_BACKGROUND_ALPHA))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(DriftIcons.Album.filled, contentDescription = null, tint = accent, modifier = Modifier.size(24.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("New releases", style = MaterialTheme.typography.titleSmall, maxLines = 1)
            Text(
                text = releasesBannerSubtitle(unseenReleaseCount),
                style = MaterialTheme.typography.bodySmall,
                color = DriftTheme.colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        UnseenDot(isVisible = true, size = 10.dp)
    }
}

@Composable
private fun ImportStatusCard(importState: ImportState, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .clip(BannerShape)
            .background(DriftTheme.colors.surfaceRaised),
    ) {
        ImportLibraryEntry(state = importState, onClick = onClick, modifier = Modifier.padding(vertical = 4.dp))
    }
}

@Composable
private fun MoreRow(entries: List<LibraryMoreEntry>, onOpen: (LibraryMoreKind) -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (entry in entries) {
            MorePill(entry = entry, onClick = { onOpen(entry.kind) })
        }
    }
}

@Composable
private fun MorePill(entry: LibraryMoreEntry, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .pressScaleClickable(onClick = onClick)
            .clip(CircleShape)
            .background(DriftTheme.colors.surfaceRaised)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = morePillIcon(entry.kind).outline,
            contentDescription = null,
            tint = DriftTheme.colors.textMuted,
            modifier = Modifier.size(16.dp),
        )
        Text(text = entry.label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

private fun morePillIcon(kind: LibraryMoreKind): DriftIcon {
    return when (kind) {
        LibraryMoreKind.NewReleases -> DriftIcons.Album
        LibraryMoreKind.EraRadio -> DriftIcons.Calendar
        LibraryMoreKind.Import -> DriftIcons.Download
    }
}
