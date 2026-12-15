package dev.letsmoe.drift.ui.screens.releases

import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.NewRelease
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.components.SectionHeader
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.navigation.openAlbum
import dev.letsmoe.drift.ui.navigation.openNewReleases

private const val PLACEMENT_MS = 320

/** Marks the release as seen and opens its album. */
@Composable
fun rememberReleaseOpener(): (NewRelease) -> Unit {
    val releasesState = LocalAppContainer.current.releasesState
    val navController = LocalNavController.current
    return { release ->
        releasesState.markSeen(release)
        navController.openAlbum(release.id)
    }
}

/**
 * Home's "New releases" row: the releases to look at first, unseen ones with a dot, and a link to
 * the page with all of them. Opening a release marks it seen, so its dot shrinks away and the card
 * keeps its place.
 */
@Composable
fun NewReleasesRow(releases: List<NewRelease>, modifier: Modifier = Modifier) {
    val navController = LocalNavController.current
    val openRelease = rememberReleaseOpener()
    Column(modifier = modifier) {
        SectionHeader(title = "New releases", actionLabel = "See all", onAction = navController::openNewReleases)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(releases, key = { release -> release.id }) { release ->
                ReleaseCard(
                    release = release,
                    onClick = { openRelease(release) },
                    modifier = Modifier.animateItem(
                        fadeInSpec = tween(PLACEMENT_MS),
                        placementSpec = tween(PLACEMENT_MS, easing = EmphasizedEasing),
                    ),
                )
            }
        }
    }
}
