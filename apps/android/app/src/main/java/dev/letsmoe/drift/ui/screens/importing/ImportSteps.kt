package dev.letsmoe.drift.ui.screens.importing

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.importing.ImportController
import dev.letsmoe.drift.importing.ImportService
import dev.letsmoe.drift.importing.ImportState
import dev.letsmoe.drift.ui.components.DriftChip
import dev.letsmoe.drift.ui.theme.DriftTheme

private val HistorySizeSpring = spring<IntSize>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)

/** What the Source step does; the screen wires each to the [ImportController]. */
internal class SourceActions(
    val onSignIn: () -> Unit,
    val onSyncNow: () -> Unit,
    val onChooseAccountContent: () -> Unit,
    val onSignOut: () -> Unit,
    val onPreviewLink: (ImportService, String) -> Unit,
    val onChooseFile: (ImportService) -> Unit,
)

internal fun LazyListScope.sourceStep(state: ImportState, actions: SourceActions) {
    item(key = "source") {
        SourceStep(state = state, actions = actions)
    }
}

@Composable
private fun SourceStep(state: ImportState, actions: SourceActions) {
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        ImportHero(modifier = Modifier.riseIn(0))
        YouTubeAccountSection(
            state = state,
            onSignIn = actions.onSignIn,
            onSync = actions.onSyncNow,
            onChoose = actions.onChooseAccountContent,
            onSignOut = actions.onSignOut,
            modifier = Modifier.riseIn(1),
        )
        OtherServicesSection(state = state, actions = actions, modifier = Modifier.riseIn(2))
    }
}

internal fun LazyListScope.previewStep(
    state: ImportState,
    controller: ImportController,
    onBack: () -> Unit,
    onImport: () -> Unit,
    onSignInAgain: () -> Unit,
) {
    val summary = state.summary ?: return
    item(key = "preview-hint") {
        PreviewHeader(provider = providerOf(state), hint = previewHint(state))
    }
    countRowItem("liked", "Liked Songs", summary.liked, state.includeLiked, controller::setIncludeLiked)
    countRowItem("albums", "Albums", summary.albums, state.includeAlbums, controller::setIncludeAlbums)
    countRowItem("artists", "Artists", summary.artists, state.includeArtists, controller::setIncludeArtists)
    countRowItem("shows", "Podcasts", summary.shows, state.includeShows, controller::setIncludeShows)
    if (summary.plays > 0) {
        item(key = "count-plays") {
            ListeningHistoryRow(state = state, onInclude = controller::setIncludePlays, onLimit = controller::setPlayTrackLimit)
        }
    }
    if (summary.playlists.isNotEmpty()) {
        item(key = "playlists-header") {
            val allSelected = state.selectedPlaylistKeys.size == summary.playlists.size
            CheckRow(
                label = "Playlists (${summary.playlists.size})",
                checked = allSelected,
                onToggle = { controller.toggleAllPlaylists() },
                isBold = true,
            )
        }
        items(summary.playlists, key = { playlist -> "playlist-${playlist.key}" }) { playlist ->
            CheckRow(
                label = playlist.name,
                detail = trackCountLabel(playlist.trackCount),
                checked = playlist.key in state.selectedPlaylistKeys,
                onToggle = { controller.togglePlaylist(playlist.key) },
                indent = 24,
            )
        }
    }
    item(key = "preview-notes") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            if (summary.trackLimit > 0) {
                DimText("Public links show at most ${summary.trackLimit} tracks per playlist; use the data export for the full playlist.")
            }
            if (state.wasCancelled) {
                BodyText("Import stopped. Tracks matched so far are remembered, so starting again continues quickly.")
            }
            ErrorText(state.errorMessage)
            if (state.sessionExpired) {
                SpringOutlinedButton(onClick = onSignInAgain) { Text("Sign in again") }
            }
        }
    }
    item(key = "preview-actions") {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            SpringTextButton(onClick = onBack) { Text("Back") }
            SpringButton(onClick = onImport, enabled = state.canStart) { Text("Import") }
        }
    }
}

/** The provider's tile beside what the preview found. */
@Composable
private fun PreviewHeader(provider: ImportProvider, hint: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).riseIn(0),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ProviderTile(provider = provider, size = 52.dp)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Here is what ${provider.label} holds", style = MaterialTheme.typography.titleMedium)
            BodyText(hint)
        }
    }
}

/** A row for what the source holds, left out when it holds none (a Last.fm export has no albums). */
private fun LazyListScope.countRowItem(
    key: String,
    label: String,
    count: Int,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    if (count <= 0) {
        return
    }
    item(key = "count-$key") {
        CountRow(label, count, checked, onChange)
    }
}

/** The listening history: a switch for it, and how many of the most played songs to match once there are many. */
@Composable
private fun ListeningHistoryRow(state: ImportState, onInclude: (Boolean) -> Unit, onLimit: (Int) -> Unit) {
    val summary = state.summary ?: return
    Column(modifier = Modifier.animateContentSize(HistorySizeSpring)) {
        CheckRow(
            label = "Listening history",
            detail = "${summary.plays} plays",
            checked = state.includePlays,
            onToggle = { onInclude(!state.includePlays) },
        )
        AnimatedVisibility(
            visible = state.includePlays,
            enter = expandVertically(HistorySizeSpring) + fadeIn(),
            exit = shrinkVertically(HistorySizeSpring) + fadeOut(),
        ) {
            PlayLimitPicker(state = state, onLimit = onLimit)
        }
    }
}

@Composable
private fun PlayLimitPicker(state: ImportState, onLimit: (Int) -> Unit) {
    val summary = state.summary ?: return
    Column(modifier = Modifier.padding(start = 24.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        DimText("Plays are added with their original times. Each song is matched to YouTube Music, so this keeps the ones you played most.")
        if (state.playLimitChoices.size > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.playLimitChoices.forEach { limit ->
                    DriftChip(
                        label = limitLabel(limit),
                        isSelected = state.playTrackLimit == limit,
                        onClick = { onLimit(limit) },
                    )
                }
            }
        }
        DimText(matchingEstimate(summary.playTracks, state))
    }
}

private fun limitLabel(limit: Int): String {
    if (limit <= 0) {
        return "All songs"
    }
    return "Top $limit"
}

private fun matchingEstimate(totalSongs: Int, state: ImportState): String {
    val songs = state.playSongsToMatch
    val minutes = ImportState.estimatedMatchMinutes(songs)
    val songText = "$songs of $totalSongs songs"
    if (minutes < 1) {
        return "Matches $songText, under a minute."
    }
    return "Matches $songText, about $minutes min."
}

private fun previewHint(state: ImportState): String {
    if (state.isAccountSource) {
        return "Choose what to bring over from your YouTube Music library."
    }
    return "Choose what to bring over. Everything is matched to YouTube Music."
}

private fun trackCountLabel(count: Int): String {
    if (count <= 0) {
        return ""
    }
    return "$count tracks"
}

@Composable
private fun CountRow(label: String, count: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    CheckRow(
        label = label,
        detail = count.toString(),
        checked = checked && count > 0,
        enabled = count > 0,
        onToggle = { onChange(!checked) },
        isCard = true,
    )
}

@Composable
private fun CheckRow(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
    detail: String = "",
    enabled: Boolean = true,
    isBold: Boolean = false,
    isCard: Boolean = false,
    indent: Int = 0,
) {
    var rowModifier = Modifier.fillMaxWidth().padding(start = indent.dp)
    if (isCard) {
        rowModifier = rowModifier
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(DriftTheme.colors.surfaceRaised)
    }
    Row(
        modifier = rowModifier.clickable(enabled = enabled, onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() }, enabled = enabled)
        var style = MaterialTheme.typography.bodyLarge
        if (isBold) {
            style = MaterialTheme.typography.titleSmall
        }
        Text(label, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (detail.isNotEmpty()) {
            Text(
                detail,
                style = MaterialTheme.typography.bodyMedium,
                color = DriftTheme.colors.textDim,
                modifier = Modifier.padding(end = 14.dp),
            )
        }
    }
}

@Composable
internal fun BodyText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = DriftTheme.colors.textMuted)
}

@Composable
internal fun DimText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = DriftTheme.colors.textDim)
}

@Composable
internal fun ErrorText(message: String) {
    if (message.isEmpty()) {
        return
    }
    Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
}
