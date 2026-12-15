package dev.letsmoe.drift.ui.components

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.Album
import dev.letsmoe.drift.core.model.Artist
import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.player.PlayerController
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.openAlbum
import dev.letsmoe.drift.ui.navigation.openArtist
import dev.letsmoe.drift.ui.navigation.openRabbitHole
import dev.letsmoe.drift.ui.share.LocalOpenShareCard
import dev.letsmoe.drift.ui.share.ShareCardRequest
import dev.letsmoe.drift.ui.theme.DriftTheme
import kotlinx.coroutines.launch

/**
 * The "more" sheet of a track, modeled on YouTube Music's: header with like toggle, then play
 * next, add to queue, save to playlist, download, radio, go to album / artist and (when
 * [onRemoveFromPlaylist] is given) remove from playlist.
 *
 * [onOpenAlbum] and [onOpenArtist] default to navigating with the app's NavController; override
 * them to also close an overlay.
 */
@Composable
fun TrackActionSheet(
    track: Track,
    onDismiss: () -> Unit,
    kind: ItemKind = ItemKind.Song,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    onOpenAlbum: ((Album) -> Unit)? = null,
    onOpenArtist: ((Artist) -> Unit)? = null,
    onOpenRabbitHole: ((Artist) -> Unit)? = null,
    reason: String = "",
) {
    val navController = LocalNavController.current
    var showPlaylistPicker by remember { mutableStateOf(false) }
    var showArtistPicker by remember { mutableStateOf(false) }
    // The artist picker serves "Go to artist" and "Rabbit hole"; this says which one asked.
    var pickerIsForRabbitHole by remember { mutableStateOf(false) }
    var showHideArtistPicker by remember { mutableStateOf(false) }
    var artistToHide by remember { mutableStateOf<Artist?>(null) }
    val hideActions = rememberHideActions()

    val openAlbum = onOpenAlbum ?: { album: Album -> navController.openAlbum(album.id) }
    val openArtist = onOpenArtist ?: { artist: Artist -> navController.openArtist(artist.id) }
    val openRabbitHole = onOpenRabbitHole ?: { artist: Artist -> navController.openRabbitHole(artist.id) }
    val linkedArtists = track.artists.filter { artist -> artist.id.isNotEmpty() }

    // The picker replaces the action sheet instead of stacking on it, so nothing shows through.
    if (!showPlaylistPicker) {
        TrackActionRows(
            track = track,
            kind = kind,
            reason = reason,
            onDismiss = onDismiss,
            onRemoveFromPlaylist = onRemoveFromPlaylist,
            onOpenAlbum = openAlbum,
            onOpenArtist = openArtist,
            onOpenRabbitHole = openRabbitHole,
            onSaveToPlaylist = { showPlaylistPicker = true },
            onPickArtist = {
                pickerIsForRabbitHole = false
                showArtistPicker = true
            },
            onPickArtistForRabbitHole = {
                pickerIsForRabbitHole = true
                showArtistPicker = true
            },
            onHideArtist = {
                if (linkedArtists.size == 1) {
                    artistToHide = linkedArtists.first()
                } else {
                    showHideArtistPicker = true
                }
            },
        )
    }

    if (showPlaylistPicker) {
        PlaylistPickerSheet(
            tracks = listOf(track),
            onDismiss = {
                showPlaylistPicker = false
                onDismiss()
            },
        )
    }
    if (showHideArtistPicker) {
        ArtistPickerDialog(
            title = "Hide artist",
            artists = linkedArtists,
            onPick = { artist ->
                showHideArtistPicker = false
                artistToHide = artist
            },
            onDismiss = { showHideArtistPicker = false },
        )
    }
    artistToHide?.let { artist ->
        ConfirmHideArtistDialog(
            artist = artist,
            onConfirm = {
                hideActions.hideArtist(artist)
                artistToHide = null
                onDismiss()
            },
            onDismiss = { artistToHide = null },
        )
    }
    if (showArtistPicker) {
        ArtistPickerDialog(
            title = "Go to artist",
            artists = linkedArtists,
            onPick = { artist ->
                showArtistPicker = false
                onDismiss()
                if (pickerIsForRabbitHole) {
                    openRabbitHole(artist)
                    return@ArtistPickerDialog
                }
                openArtist(artist)
            },
            onDismiss = { showArtistPicker = false },
        )
    }
}

@Composable
private fun TrackActionRows(
    track: Track,
    kind: ItemKind,
    reason: String,
    onDismiss: () -> Unit,
    onRemoveFromPlaylist: (() -> Unit)?,
    onOpenAlbum: (Album) -> Unit,
    onOpenArtist: (Artist) -> Unit,
    onOpenRabbitHole: (Artist) -> Unit,
    onSaveToPlaylist: () -> Unit,
    onPickArtist: () -> Unit,
    onPickArtistForRabbitHole: () -> Unit,
    onHideArtist: () -> Unit,
) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val openShareCard = LocalOpenShareCard.current
    val hideActions = rememberHideActions()
    val hiddenItems by container.hiddenState.items.collectAsStateWithLifecycle()
    val isSongHidden = hiddenItems.songs.any { song -> song.track.videoId == track.videoId }
    // Outlives the sheet, which closes right after starting the radio.
    val scope = container.applicationScope
    val linkedArtists = track.artists.filter { artist -> artist.id.isNotEmpty() }
    val linkedAlbum = track.album?.takeIf { album -> album.id.isNotEmpty() }

    FloatingSheet(onDismiss = onDismiss) { dismiss ->
        TrackSheetHeader(track = track, kind = kind, reason = reason)
        SheetDivider()
        ActionRow(DriftIcons.SkipForward, "Play next", {
            container.playerController.playNext(listOf(track))
            Toast.makeText(context, "Playing next", Toast.LENGTH_SHORT).show()
            dismiss()
        })
        ActionRow(DriftIcons.Queue, "Add to queue", {
            container.playerController.addToQueue(listOf(track))
            Toast.makeText(context, "Added to queue", Toast.LENGTH_SHORT).show()
            dismiss()
        })
        ActionRow(DriftIcons.AddToPlaylist, "Save to playlist", { onSaveToPlaylist() })
        DownloadActionRow(track = track, kind = kind, dismiss = dismiss)
        ActionRow(DriftIcons.Radio, "Start radio", {
            scope.launch { startRadio(container.core, container.playerController, track, context) }
            dismiss()
        })
        ActionRow(DriftIcons.Share, "Share", {
            openShareCard(ShareCardRequest(track = track))
            dismiss()
        })
        FeedbackActionRows(track = track, kind = kind, dismiss = dismiss)
        if (linkedAlbum != null) {
            ActionRow(DriftIcons.Album, "Go to album", {
                dismiss()
                onOpenAlbum(linkedAlbum)
            })
        }
        if (linkedArtists.size == 1) {
            ActionRow(DriftIcons.Artist, "Go to artist", {
                dismiss()
                onOpenArtist(linkedArtists.first())
            })
        }
        if (linkedArtists.size > 1) {
            ActionRow(DriftIcons.Artist, "Go to artist", { onPickArtist() })
        }
        if (linkedArtists.size == 1) {
            ActionRow(DriftIcons.Rabbit, "Rabbit hole", {
                dismiss()
                onOpenRabbitHole(linkedArtists.first())
            })
        }
        if (linkedArtists.size > 1) {
            ActionRow(DriftIcons.Rabbit, "Rabbit hole", { onPickArtistForRabbitHole() })
        }
        if (onRemoveFromPlaylist != null) {
            ActionRow(DriftIcons.Remove, "Remove from playlist", {
                onRemoveFromPlaylist()
                dismiss()
            })
        }
        if (kind != ItemKind.Episode) {
            HideRows(
                isSongHidden = isSongHidden,
                hasArtist = linkedArtists.isNotEmpty(),
                onHideSong = {
                    hideActions.hideSong(track)
                    dismiss()
                },
                onUnhideSong = {
                    hideActions.unhideSong(track)
                    dismiss()
                },
                onHideArtist = onHideArtist,
            )
        }
    }
}

@Composable
private fun HideRows(
    isSongHidden: Boolean,
    hasArtist: Boolean,
    onHideSong: () -> Unit,
    onUnhideSong: () -> Unit,
    onHideArtist: () -> Unit,
) {
    if (isSongHidden) {
        ActionRow(DriftIcons.Hidden, "Unhide song", onUnhideSong, isActive = true)
    } else {
        ActionRow(DriftIcons.Hidden, "Hide song", onHideSong)
    }
    if (hasArtist) {
        ActionRow(DriftIcons.Hidden, "Hide artist", onHideArtist)
    }
}

private suspend fun startRadio(core: DriftCore, player: PlayerController, seed: Track, context: Context) {
    try {
        val radioTracks = core.radio(seed.videoId).filter { track -> track.videoId != seed.videoId }
        player.playTracks(listOf(seed) + radioTracks, ItemKind.Song, 0, "radio")
    } catch (error: Exception) {
        Toast.makeText(context, error.message ?: "Could not start radio", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun TrackSheetHeader(track: Track, kind: ItemKind, reason: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Cover(track.thumbnails, size = 52.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = trackSubtitle(track),
                style = MaterialTheme.typography.bodySmall,
                color = DriftTheme.colors.textDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (reason.isNotEmpty()) {
                Text(
                    text = reason,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        LikeButton(track = track, kind = kind, idleTint = DriftTheme.colors.textMuted)
    }
}

/** "Artist • Album" for track rows and sheets. */
fun trackSubtitle(track: Track): String {
    val albumName = track.album?.name.orEmpty()
    if (albumName.isEmpty()) {
        return track.artistNames
    }
    if (track.artists.isEmpty()) {
        return albumName
    }
    return "${track.artistNames} • $albumName"
}

@Composable
private fun ArtistPickerDialog(title: String, artists: List<Artist>, onPick: (Artist) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                for (artist in artists) {
                    Text(
                        text = artist.name,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onPick(artist) }
                            .padding(vertical = 12.dp, horizontal = 8.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Asks for a playlist name; [onCreate] receives the trimmed, non-empty name. */
@Composable
fun NewPlaylistDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New playlist") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text("Name") },
                modifier = Modifier.focusRequester(focusRequester),
            )
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name.trim()) }, enabled = name.isNotBlank()) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
