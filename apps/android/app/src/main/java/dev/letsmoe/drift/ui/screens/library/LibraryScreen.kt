package dev.letsmoe.drift.ui.screens.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.DownloadSummary
import dev.letsmoe.drift.core.model.JamState
import dev.letsmoe.drift.ui.navigation.openEraRadio
import dev.letsmoe.drift.ui.navigation.openJam
import dev.letsmoe.drift.ui.screens.era.EraLibraryEntry
import dev.letsmoe.drift.ui.screens.jam.JamLibraryEntry
import dev.letsmoe.drift.importing.ImportState
import dev.letsmoe.drift.ui.screens.downloads.DownloadsLibraryEntry
import dev.letsmoe.drift.ui.navigation.openDownloads
import dev.letsmoe.drift.ui.navigation.openHistory
import dev.letsmoe.drift.ui.navigation.openNewReleases
import dev.letsmoe.drift.ui.screens.releases.NewReleasesLibraryEntry
import dev.letsmoe.drift.releases.unseenCountOf
import dev.letsmoe.drift.ui.navigation.openRecap
import dev.letsmoe.drift.ui.screens.history.HistoryLibraryEntry
import dev.letsmoe.drift.ui.screens.recap.RecapLibraryEntry
import dev.letsmoe.drift.ui.LocalBottomOverlayPadding
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.appViewModel
import dev.letsmoe.drift.ui.components.NewPlaylistDialog
import dev.letsmoe.drift.ui.components.DriftChip
import dev.letsmoe.drift.ui.components.RootTopBar
import dev.letsmoe.drift.ui.components.SearchAction
import dev.letsmoe.drift.ui.formatSongCount
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.openAlbum
import dev.letsmoe.drift.ui.navigation.openArtist
import dev.letsmoe.drift.ui.navigation.openImport
import dev.letsmoe.drift.ui.navigation.openLikedSongs
import dev.letsmoe.drift.ui.navigation.openLocalPlaylist
import dev.letsmoe.drift.ui.navigation.openPlaylist
import dev.letsmoe.drift.ui.navigation.openPodcast
import dev.letsmoe.drift.ui.screens.importing.ImportLibraryEntry
import dev.letsmoe.drift.ui.navigation.openSearch
import dev.letsmoe.drift.ui.navigation.openSettings
import dev.letsmoe.drift.ui.navigation.openSmartPlaylist
import dev.letsmoe.drift.ui.showToastOnFailure
import dev.letsmoe.drift.ui.theme.DriftTheme
import androidx.navigation.NavController
import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.ui.LocalAppContainer
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(modifier: Modifier = Modifier) {
    val viewModel = appViewModel { container -> LibraryViewModel(container.core, container.libraryState) }
    val navController = LocalNavController.current
    val context = LocalContext.current
    val scope = LocalAppContainer.current.applicationScope
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val sort by viewModel.sort.collectAsStateWithLifecycle()
    val likedCount by viewModel.likedCount.collectAsStateWithLifecycle()
    val importState by LocalAppContainer.current.importController.state.collectAsStateWithLifecycle()
    val downloadSummary by LocalAppContainer.current.downloadsState.summary.collectAsStateWithLifecycle()
    val jamState by LocalAppContainer.current.jamController.state.collectAsStateWithLifecycle()
    val releases by LocalAppContainer.current.releasesState.releases.collectAsStateWithLifecycle()
    val unseenReleaseCount = unseenCountOf(releases)
    var showNewPlaylistDialog by remember { mutableStateOf(false) }
    var showNewSmartPlaylistSheet by remember { mutableStateOf(false) }
    var sheetEntry by remember { mutableStateOf<LibraryEntry?>(null) }
    LaunchedEffect(Unit) { viewModel.refreshSmartPlaylists() }

    Column(modifier = modifier.fillMaxSize()) {
        RootTopBar(title = "Your Library") {
            SearchAction(onClick = { navController.openSearch() })
            IconButton(onClick = navController::openSettings) {
                Icon(DriftIcons.Settings.outline, contentDescription = "Settings")
            }
            IconButton(onClick = { showNewPlaylistDialog = true }) {
                Icon(DriftIcons.Add.outline, contentDescription = "New playlist")
            }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = LocalBottomOverlayPadding.current)) {
            item { FilterBar(selected = filter, onToggle = viewModel::toggleFilter) }
            item { SortRow(sort = sort, onToggle = viewModel::toggleSort) }
            pinnedEntries(
                filter = filter,
                likedCount = likedCount,
                importState = importState,
                downloadSummary = downloadSummary,
                jamState = jamState,
                unseenReleaseCount = unseenReleaseCount,
                onNewSmartPlaylist = { showNewSmartPlaylistSheet = true },
                onOpenLikedSongs = navController::openLikedSongs,
                onOpenNewReleases = navController::openNewReleases,
                onOpenHistory = navController::openHistory,
                onOpenRecap = navController::openRecap,
                onOpenDownloads = navController::openDownloads,
                onOpenImport = navController::openImport,
                onOpenJam = navController::openJam,
                onOpenEraRadio = navController::openEraRadio,
            )
            items(entries, key = { entry -> entry.key }) { entry ->
                LibraryRow(
                    title = entry.title,
                    subtitle = entry.subtitle,
                    playContext = entry.playContext,
                    thumbnails = entry.thumbnails,
                    isCircle = entry.isCircle,
                    isSmart = entry.isSmart,
                    onClick = { openEntry(navController, entry) },
                    onLongClick = { sheetEntry = entry },
                    modifier = Modifier.animateItem(),
                )
            }
            if (entries.isEmpty()) {
                item { EmptyLibrary(isFiltered = filter != null) }
            }
        }
    }

    if (showNewPlaylistDialog) {
        NewPlaylistDialog(
            onDismiss = { showNewPlaylistDialog = false },
            onCreate = { name ->
                showNewPlaylistDialog = false
                scope.launch {
                    showToastOnFailure(context) {
                        val created = viewModel.libraryState.createPlaylist(name)
                        navController.openLocalPlaylist(created.id)
                    }
                }
            },
        )
    }
    if (showNewSmartPlaylistSheet) {
        NewSmartPlaylistSheet(
            libraryState = viewModel.libraryState,
            onDismiss = { showNewSmartPlaylistSheet = false },
        )
    }
    val entryForSheet = sheetEntry
    if (entryForSheet != null) {
        LibraryEntrySheet(
            entry = entryForSheet,
            libraryState = viewModel.libraryState,
            onDismiss = { sheetEntry = null },
        )
    }
}

private fun openEntry(navController: NavController, entry: LibraryEntry) {
    when (entry) {
        is LibraryEntry.LocalPlaylist -> navController.openLocalPlaylist(entry.summary.id)
        is LibraryEntry.SmartPlaylist -> navController.openSmartPlaylist(entry.summary.id)
        is LibraryEntry.Saved -> openSavedItem(navController, entry)
    }
}

private fun openSavedItem(navController: NavController, entry: LibraryEntry.Saved) {
    val id = entry.item.id
    when (entry.item.kind) {
        ItemKind.Album -> navController.openAlbum(id)
        ItemKind.Playlist -> navController.openPlaylist(id)
        ItemKind.Artist -> navController.openArtist(id)
        ItemKind.Podcast -> navController.openPodcast(id)
        ItemKind.Song, ItemKind.Episode -> Unit
    }
}

@Composable
private fun FilterBar(selected: LibraryFilter?, onToggle: (LibraryFilter) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(LibraryFilter.entries) { filter ->
            DriftChip(label = filter.label, isSelected = filter == selected, onClick = { onToggle(filter) })
        }
    }
}

@Composable
private fun SortRow(sort: LibrarySort, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(DriftIcons.Clock.outline, contentDescription = null, tint = DriftTheme.colors.textMuted)
        Text(text = sort.label, style = MaterialTheme.typography.labelLarge)
    }
}

/** Rows pinned above the list: Liked Songs, then History, Downloads, Jam and the import entry (always visible, whatever the filter). */
private fun LazyListScope.pinnedEntries(
    filter: LibraryFilter?,
    likedCount: Int,
    importState: ImportState,
    downloadSummary: DownloadSummary,
    jamState: JamState,
    unseenReleaseCount: Int,
    onNewSmartPlaylist: () -> Unit,
    onOpenLikedSongs: () -> Unit,
    onOpenNewReleases: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenRecap: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenJam: () -> Unit,
    onOpenEraRadio: () -> Unit,
) {
    val showsLikedSongs = filter == null || filter == LibraryFilter.Playlists
    if (showsLikedSongs) {
        item(key = "pinned-liked") {
            LibraryRow(
                title = "Liked Songs",
                subtitle = "Playlist • ${formatSongCount(likedCount)}",
                playContext = "liked",
                onClick = onOpenLikedSongs,
                cover = { LikedSongsCover() },
            )
        }
        item(key = "pinned-new-smart-playlist") {
            NewSmartPlaylistEntry(onClick = onNewSmartPlaylist)
        }
    }
    item(key = "pinned-new-releases") {
        NewReleasesLibraryEntry(unseenCount = unseenReleaseCount, onClick = onOpenNewReleases)
    }
    item(key = "pinned-history") {
        HistoryLibraryEntry(onClick = onOpenHistory)
    }
    item(key = "pinned-recap") {
        RecapLibraryEntry(onClick = onOpenRecap)
    }
    item(key = "pinned-downloads") {
        DownloadsLibraryEntry(summary = downloadSummary, onClick = onOpenDownloads)
    }
    item(key = "pinned-jam") {
        JamLibraryEntry(state = jamState, onClick = onOpenJam)
    }
    item(key = "pinned-era-radio") {
        EraLibraryEntry(onClick = onOpenEraRadio)
    }
    item(key = "pinned-import") {
        ImportLibraryEntry(state = importState, onClick = onOpenImport)
    }
}

@Composable
private fun EmptyLibrary(isFiltered: Boolean) {
    var message = "Playlists you create and albums, artists and podcasts you save will show up here."
    if (isFiltered) {
        message = "Nothing here yet."
    }
    Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = DriftTheme.colors.textDim,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
    )
}
