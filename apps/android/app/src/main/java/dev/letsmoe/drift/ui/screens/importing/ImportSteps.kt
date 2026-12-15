package dev.letsmoe.drift.ui.screens.importing

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.ImportCategoryCount
import dev.letsmoe.drift.core.model.ImportPlaylistResult
import dev.letsmoe.drift.core.model.ImportResult
import dev.letsmoe.drift.core.model.ImportUnmatchedItem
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
        YouTubeAccountSection(
            state = state,
            onSignIn = actions.onSignIn,
            onSync = actions.onSyncNow,
            onChoose = actions.onChooseAccountContent,
            onSignOut = actions.onSignOut,
        )
        OtherServicesSection(state = state, actions = actions)
    }
}

internal fun LazyListScope.loadingStep() {
    item(key = "loading") {
        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 64.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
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
        BodyText(previewHint(state))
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

internal fun LazyListScope.runningStep(state: ImportState, onCancel: () -> Unit) {
    item(key = "running") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 16.dp)) {
            Text(state.phaseLabel, style = MaterialTheme.typography.titleMedium)
            ProgressBar(state)
            val progress = state.progress
            if (progress != null && progress.current.isNotBlank()) {
                DimText(progress.current)
            }
            DimText("You can leave this screen. The import keeps running and shows its progress in a notification.")
            SpringOutlinedButton(onClick = onCancel) { Text("Cancel import") }
        }
    }
}

@Composable
private fun ProgressBar(state: ImportState) {
    ImportProgressBar(state)
    val progress = state.progress
    if (progress != null && progress.total > 0) {
        DimText("${progress.done} of ${progress.total}")
    }
}

internal fun LazyListScope.doneStep(
    state: ImportState,
    onOpenPlaylist: (String) -> Unit,
    onDone: () -> Unit,
) {
    val result = state.result ?: return
    item(key = "done-title") {
        Text("Import finished", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
    }
    val categoryRows = listOf(
        "Liked Songs" to result.liked,
        "Albums" to result.albums,
        "Artists" to result.artists,
        "Podcasts" to result.shows,
    )
    items(categoryRows.filter { (_, count) -> count.matched + count.unmatched > 0 }, key = { (label, _) -> "result-$label" }) {
            (label, count) ->
        ResultRow(label = label, detail = categoryDetail(count, state.isAccountSource), onClick = null)
    }
    if (result.plays.matched + result.plays.unmatched > 0) {
        item(key = "result-history") {
            ResultRow(label = "Listening history", detail = historyDetail(result), onClick = null)
        }
    }
    if (result.playlists.isNotEmpty()) {
        item(key = "result-playlists") { SectionTitle("Playlists") }
        items(result.playlists, key = { playlist -> "result-playlist-${playlist.key}" }) { playlist ->
            ResultRow(
                label = playlist.name,
                detail = playlistDetail(playlist),
                onClick = playlistClickHandler(playlist, onOpenPlaylist),
            )
        }
    }
    if (result.unmatched.isNotEmpty()) {
        item(key = "unmatched-title") { SectionTitle("Not found on YouTube Music (${result.unmatched.size})") }
        items(result.unmatched.size, key = { index -> "unmatched-$index" }) { index ->
            UnmatchedRow(result.unmatched[index])
        }
    }
    item(key = "done-action") {
        SpringButton(onClick = onDone, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) { Text("Done") }
    }
}

private fun playlistClickHandler(playlist: ImportPlaylistResult, onOpen: (String) -> Unit): (() -> Unit)? {
    if (playlist.playlistId.isEmpty()) {
        return null
    }
    return { onOpen(playlist.playlistId) }
}

private fun categoryDetail(count: ImportCategoryCount, isAccountSource: Boolean): String {
    // An account import brings exact items over, so nothing is "matched".
    var doneWord = "matched"
    if (isAccountSource) {
        doneWord = "imported"
    }
    if (count.unmatched == 0) {
        return "${count.matched} $doneWord"
    }
    return "${count.matched} $doneWord, ${count.unmatched} not found"
}

private fun historyDetail(result: ImportResult): String {
    val plays = result.plays
    val matched = "${result.playCount} plays of ${plays.matched} songs"
    if (plays.unmatched == 0) {
        return matched
    }
    return "$matched, ${plays.unmatched} songs not found"
}

private fun playlistDetail(playlist: ImportPlaylistResult): String {
    if (playlist.unmatched == 0) {
        return "${playlist.matched} songs"
    }
    return "${playlist.matched} songs, ${playlist.unmatched} not found"
}

private fun trackCountLabel(count: Int): String {
    if (count <= 0) {
        return ""
    }
    return "$count tracks"
}

@Composable
private fun CountRow(label: String, count: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    CheckRow(label = label, detail = count.toString(), checked = checked && count > 0, enabled = count > 0, onToggle = { onChange(!checked) })
}

@Composable
private fun CheckRow(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
    detail: String = "",
    enabled: Boolean = true,
    isBold: Boolean = false,
    indent: Int = 0,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onToggle)
            .padding(start = indent.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() }, enabled = enabled)
        var style = MaterialTheme.typography.bodyLarge
        if (isBold) {
            style = MaterialTheme.typography.titleSmall
        }
        Text(label, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (detail.isNotEmpty()) {
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = DriftTheme.colors.textDim)
        }
    }
}

@Composable
private fun ResultRow(label: String, detail: String, onClick: (() -> Unit)?) {
    var modifier = Modifier.fillMaxWidth()
    if (onClick != null) {
        modifier = modifier.clickable(onClick = onClick)
    }
    Column(modifier = modifier.padding(vertical = 10.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        DimText(detail)
    }
}

@Composable
private fun UnmatchedRow(item: ImportUnmatchedItem) {
    val subtitle = (item.artists + item.playlist).filter { it.isNotBlank() }.joinToString(" • ")
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(item.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (subtitle.isNotEmpty()) {
            DimText(subtitle)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 20.dp, bottom = 4.dp))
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
