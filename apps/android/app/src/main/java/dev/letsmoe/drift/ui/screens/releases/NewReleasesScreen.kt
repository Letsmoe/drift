package dev.letsmoe.drift.ui.screens.releases

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import dev.letsmoe.drift.core.model.NewRelease
import dev.letsmoe.drift.releases.ReleaseSection
import dev.letsmoe.drift.releases.groupReleases
import dev.letsmoe.drift.releases.unseenCountOf
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.LocalBottomOverlayPadding
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.components.DetailTopBar
import dev.letsmoe.drift.ui.components.DriftPullToRefresh
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.theme.Canvas
import dev.letsmoe.drift.ui.theme.DriftTheme
import java.time.Instant

private const val STICKY_HEADER_ALPHA = 0.94f
private const val PLACEMENT_MS = 320

/**
 * Every new release, grouped by how long ago Drift first saw it: this week, this month, earlier.
 * Tapping one opens its album and clears its dot; the check in the top bar clears them all.
 * Pulling down reads the artists' pages again.
 */
@Composable
fun NewReleasesScreen(modifier: Modifier = Modifier) {
    val releasesState = LocalAppContainer.current.releasesState
    val navController = LocalNavController.current
    val releases by releasesState.releases.collectAsStateWithLifecycle()
    val isRefreshing by releasesState.isRefreshing.collectAsStateWithLifecycle()
    val openRelease = rememberReleaseOpener()
    val sections = remember(releases) { groupReleases(releases, Instant.now()) }
    val hasUnseen = unseenCountOf(releases) > 0

    Column(modifier = modifier.fillMaxSize()) {
        DetailTopBar(title = "New releases", onBack = { navController.popBackStack() }) {
            AnimatedVisibility(visible = hasUnseen, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
                IconButton(onClick = releasesState::markAllSeen) {
                    Icon(DriftIcons.Check.outline, contentDescription = "Mark all as seen")
                }
            }
        }
        DriftPullToRefresh(isRefreshing = isRefreshing, onRefresh = releasesState::refresh) {
            if (sections.isEmpty()) {
                EmptyReleases()
            } else {
                ReleaseList(sections = sections, onOpen = openRelease)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReleaseList(sections: List<ReleaseSection>, onOpen: (NewRelease) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = LocalBottomOverlayPadding.current),
    ) {
        for (section in sections) {
            sectionItems(section, onOpen)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun LazyListScope.sectionItems(
    section: ReleaseSection,
    onOpen: (NewRelease) -> Unit,
) {
    stickyHeader(key = "group-${section.group.name}") {
        GroupHeader(label = section.group.label, modifier = Modifier.animateItem())
    }
    items(section.releases, key = { release -> release.id }) { release ->
        ReleaseRow(
            release = release,
            onClick = { onOpen(release) },
            modifier = Modifier.animateItem(
                fadeInSpec = tween(PLACEMENT_MS),
                placementSpec = tween(PLACEMENT_MS, easing = EmphasizedEasing),
            ),
        )
    }
}

@Composable
private fun GroupHeader(label: String, modifier: Modifier = Modifier) {
    Text(
        text = label,
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier
            .fillMaxWidth()
            .background(Canvas.copy(alpha = STICKY_HEADER_ALPHA))
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
    )
}

@Composable
private fun EmptyReleases() {
    Column(
        // Scrollable, so pulling down still refreshes an empty page.
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 32.dp, end = 32.dp, top = 120.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(DriftIcons.Album.outline, contentDescription = null, tint = DriftTheme.colors.textDim)
        Text(
            text = "New albums and singles from artists you follow or listen to a lot show up here.",
            style = MaterialTheme.typography.bodyMedium,
            color = DriftTheme.colors.textDim,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}
