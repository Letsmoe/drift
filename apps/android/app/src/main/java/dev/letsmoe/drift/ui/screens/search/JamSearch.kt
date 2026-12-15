package dev.letsmoe.drift.ui.screens.search

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.jam.hostNameOf
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.components.TrackRow
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.theme.DriftTheme

private const val ADDED_SWAP_MS = 180

/** True on the page opened by "Add songs" in a jam: songs are added to the jam instead of played. */
internal val LocalSearchAddsToJam = compositionLocalOf { false }

/** The strip under the search field that says where tapped songs go. */
@Composable
internal fun AddToJamBanner(onDone: () -> Unit) {
    val jamState by LocalAppContainer.current.jamController.state.collectAsStateWithLifecycle()
    val hostName = hostNameOf(jamState)
    var title = "Adding to the jam"
    if (hostName.isNotEmpty()) {
        title = "Adding to $hostName's jam"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(DriftTheme.colors.surfaceRaised)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        TextButton(onClick = onDone) { Text("Done") }
    }
}

/** The plus that adds a track to the jam; it turns into a check once the track is in. */
@Composable
internal fun JamAddButton(isAdded: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        AnimatedContent(
            targetState = isAdded,
            transitionSpec = {
                (fadeIn(tween(ADDED_SWAP_MS)) + scaleIn(spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), initialScale = 0.5f)) togetherWith
                    (fadeOut(tween(ADDED_SWAP_MS)) + scaleOut(targetScale = 0.5f))
            },
            label = "jamAdded",
        ) { added ->
            if (added) {
                Icon(DriftIcons.Check.outline, contentDescription = "Added to the jam", tint = MaterialTheme.colorScheme.primary)
            } else {
                Icon(DriftIcons.Add.outline, contentDescription = "Add to the jam")
            }
        }
    }
}

/** A track row of the results page in jam mode: tapping it or its plus adds it, once. */
@Composable
internal fun JamTrackResultRow(track: Track, kind: ItemKind, modifier: Modifier = Modifier, detail: (@Composable () -> Unit)? = null) {
    val controller = LocalAppContainer.current.jamController
    val addedVideoIds by controller.addedVideoIds.collectAsStateWithLifecycle()
    val isAdded = track.videoId in addedVideoIds
    val add = {
        if (!isAdded) {
            controller.add(track)
        }
    }
    TrackRow(
        track = track,
        kind = kind,
        onClick = add,
        modifier = modifier,
        trailing = { JamAddButton(isAdded = isAdded, onClick = add) },
        swipeToSave = false,
        detail = detail,
    )
}
