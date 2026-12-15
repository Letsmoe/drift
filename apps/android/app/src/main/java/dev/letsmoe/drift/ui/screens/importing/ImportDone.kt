package dev.letsmoe.drift.ui.screens.importing

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.ImportCategoryCount
import dev.letsmoe.drift.core.model.ImportPlaylistResult
import dev.letsmoe.drift.core.model.ImportResult
import dev.letsmoe.drift.core.model.ImportUnmatchedItem
import dev.letsmoe.drift.importing.ImportState
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.theme.DriftTheme
import dev.letsmoe.drift.ui.theme.SurfaceHover

private const val RING_DRAW_MS = 900
private const val COUNT_MS = 1100
private const val CHECK_SPRING_STIFFNESS = Spring.StiffnessMediumLow

private class ResultCategory(val icon: ImageVector, val label: String, val count: ImportCategoryCount)

internal fun LazyListScope.doneStep(
    state: ImportState,
    onOpenPlaylist: (String) -> Unit,
    onDone: () -> Unit,
) {
    val result = state.result ?: return
    item(key = "done-title") {
        DoneHeader(provider = providerOf(state), total = totalBroughtOver(result))
    }
    val categories = categoriesOf(result).filter { category -> category.count.matched + category.count.unmatched > 0 }
    items(categories.size, key = { index -> "result-${categories[index].label}" }) { index ->
        val category = categories[index]
        ResultRow(
            icon = category.icon,
            label = category.label,
            detail = categoryDetail(category.count, state.isAccountSource),
            provider = providerOf(state),
            onClick = null,
            modifier = Modifier.riseIn(index + 1),
        )
    }
    if (result.plays.matched + result.plays.unmatched > 0) {
        item(key = "result-history") {
            ResultRow(DriftIcons.Clock.outline, "Listening history", historyDetail(result), providerOf(state), onClick = null)
        }
    }
    if (result.playlists.isNotEmpty()) {
        item(key = "result-playlists") { SectionTitle("Playlists") }
        items(result.playlists, key = { playlist -> "result-playlist-${playlist.key}" }) { playlist ->
            ResultRow(
                icon = DriftIcons.Playlist.outline,
                label = playlist.name,
                detail = playlistDetail(playlist),
                provider = providerOf(state),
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

private fun categoriesOf(result: ImportResult): List<ResultCategory> =
    listOf(
        ResultCategory(DriftIcons.Heart.outline, "Liked Songs", result.liked),
        ResultCategory(DriftIcons.Album.outline, "Albums", result.albums),
        ResultCategory(DriftIcons.Artist.outline, "Artists", result.artists),
        ResultCategory(DriftIcons.Podcast.outline, "Podcasts", result.shows),
    )

/** A ring that draws itself around a check, then the number of items brought over counting up. */
@Composable
private fun DoneHeader(provider: ImportProvider, total: Int) {
    val brand = brandOf(provider)
    val ringSweep = remember { Animatable(0f) }
    val checkScale = remember { Animatable(0f) }
    var countTarget by remember { mutableIntStateOf(0) }
    val shownCount by animateIntAsState(countTarget, tween(COUNT_MS, easing = EmphasizedEasing), label = "doneCount")
    LaunchedEffect(total) {
        countTarget = total
        ringSweep.animateTo(1f, tween(RING_DRAW_MS, easing = EmphasizedEasing))
        checkScale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = CHECK_SPRING_STIFFNESS))
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(modifier = Modifier.size(112.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.size(112.dp)) {
                val strokeWidth = 8.dp.toPx()
                val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)
                drawArc(SurfaceHover, 0f, 360f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(strokeWidth))
                val brush = Brush.sweepGradient(listOf(brand.deep, brand.bright, brand.deep))
                drawArc(brush, -90f, 360f * ringSweep.value, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(strokeWidth, cap = StrokeCap.Round))
            }
            Icon(
                imageVector = DriftIcons.Check.outline,
                contentDescription = null,
                tint = brand.bright,
                modifier = Modifier.size(48.dp).scale(checkScale.value),
            )
        }
        Text("Import finished", style = MaterialTheme.typography.titleLarge)
        Text(shownCount.toString(), style = MaterialTheme.typography.displaySmall)
        Text(
            "brought over from ${provider.label}",
            style = MaterialTheme.typography.bodyMedium,
            color = DriftTheme.colors.textMuted,
        )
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

@Composable
private fun ResultRow(
    icon: ImageVector,
    label: String,
    detail: String,
    provider: ImportProvider,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var rowModifier = modifier
        .fillMaxWidth()
        .padding(vertical = 4.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(DriftTheme.colors.surfaceRaised)
    if (onClick != null) {
        rowModifier = rowModifier.clickable(onClick = onClick)
    }
    Row(
        modifier = rowModifier.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier.size(36.dp).clip(CircleShape).background(brandOf(provider).deep.copy(alpha = ICON_BACKGROUND_ALPHA)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = brandOf(provider).bright, modifier = Modifier.size(20.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            DimText(detail)
        }
    }
}

private const val ICON_BACKGROUND_ALPHA = 0.55f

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
