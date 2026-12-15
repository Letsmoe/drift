package dev.letsmoe.drift.ui.screens.recap

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.letsmoe.drift.core.model.Recap
import dev.letsmoe.drift.core.model.RecapAlbum
import dev.letsmoe.drift.core.model.RecapArtist
import dev.letsmoe.drift.core.model.RecapPeriod
import dev.letsmoe.drift.core.model.RecapSong
import dev.letsmoe.drift.core.model.Thumbnail
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.LocalBottomOverlayPadding
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.components.Cover
import dev.letsmoe.drift.ui.components.EnsureRatings
import dev.letsmoe.drift.ui.components.SectionHeader
import dev.letsmoe.drift.ui.components.TrackRow
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.navigation.openAlbum
import dev.letsmoe.drift.ui.navigation.openArtist
import dev.letsmoe.drift.ui.theme.DriftTheme
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

private const val RECAP_CONTEXT = "recap"
private const val COUNT_UP_MS = 1200
private const val BAR_GROW_MS = 800
private const val BAR_STAGGER_MS = 80
private const val CHANGE_FADE_START = 0.4f
private const val HERO_AMOUNT_SIZE_SP = 72
private const val HERO_AMOUNT_LINE_SP = 76
private val RANK_WIDTH = 28.dp
private val ROW_COVER_SIZE = 48.dp
private val ROW_TEXT_START = 16.dp + RANK_WIDTH + 12.dp + ROW_COVER_SIZE + 12.dp

/** One period's recap, or the empty state when there is too little to show. */
@Composable
fun RecapContent(recap: Recap, period: RecapPeriod, accent: Color, modifier: Modifier = Modifier) {
    if (!hasEnoughListening(recap.totals)) {
        EmptyRecap(period = period, plays = recap.totals.plays, modifier = modifier)
        return
    }
    RecapBody(recap = recap, period = period, accent = accent, modifier = modifier)
}

@Composable
private fun RecapBody(recap: Recap, period: RecapPeriod, accent: Color, modifier: Modifier = Modifier) {
    val reveal = remember(recap) { Animatable(0f) }
    LaunchedEffect(recap) {
        reveal.animateTo(1f, tween(COUNT_UP_MS, easing = EmphasizedEasing))
    }
    var songsExpanded by remember { mutableStateOf(false) }
    var artistsExpanded by remember { mutableStateOf(false) }
    var albumsExpanded by remember { mutableStateOf(false) }
    val songTracks = remember(recap) { recap.topSongs.map { song -> song.track } }
    EnsureRatings(songTracks)

    LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomOverlayPadding.current)) {
        item(key = "hero") {
            RecapHero(recap = recap, period = period, accent = accent, progress = { reveal.value })
        }
        item(key = "chart") {
            ListeningChartCard(
                recap = recap,
                period = period,
                accent = accent,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        songSection(recap.topSongs, songTracks, songsExpanded, accent) { songsExpanded = !songsExpanded }
        artistSection(recap.topArtists, artistsExpanded, accent) { artistsExpanded = !artistsExpanded }
        albumSection(recap.topAlbums, albumsExpanded, accent) { albumsExpanded = !albumsExpanded }
    }
}

@Composable
private fun RecapHero(recap: Recap, period: RecapPeriod, accent: Color, progress: () -> Float) {
    val locale = remember { Locale.getDefault() }
    val heroTime = remember(recap) { heroTimeOf(recap.totals.listeningSeconds) }
    val rangeLabel = remember(recap) {
        recapRangeLabel(period, recapLocalDate(recap.since), recapLocalDate(recap.until), locale)
    }
    val change = remember(recap) {
        recapChange(recap.totals.listeningSeconds, recap.previous.listeningSeconds, period)
    }
    val countedAmount = heroTime.amount * progress()
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp)) {
        Text(text = rangeLabel.uppercase(locale), style = MaterialTheme.typography.labelMedium, color = accent)
        Text(
            text = "You listened for",
            style = MaterialTheme.typography.bodyLarge,
            color = DriftTheme.colors.textMuted,
            modifier = Modifier.padding(top = 4.dp),
        )
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = formatHeroAmount(countedAmount, heroTime.decimals, locale),
                style = MaterialTheme.typography.displaySmall.copy(
                    fontSize = HERO_AMOUNT_SIZE_SP.sp,
                    lineHeight = HERO_AMOUNT_LINE_SP.sp,
                    fontFeatureSettings = "tnum",
                ),
            )
            Text(
                text = heroTime.unit,
                style = MaterialTheme.typography.titleMedium,
                color = DriftTheme.colors.textMuted,
                modifier = Modifier.padding(start = 8.dp, bottom = 14.dp),
            )
        }
        val changeAlpha = ((progress() - CHANGE_FADE_START) / (1f - CHANGE_FADE_START)).coerceIn(0f, 1f)
        ChangeLine(change = change, accent = accent, modifier = Modifier.alpha(changeAlpha))
        StatsRow(recap = recap, progress = progress(), modifier = Modifier.padding(top = 20.dp))
        BusiestDayLine(recap = recap, locale = locale, modifier = Modifier.alpha(changeAlpha))
    }
}

@Composable
private fun ChangeLine(change: RecapChange, accent: Color, modifier: Modifier = Modifier) {
    if (change.label.isEmpty()) {
        return
    }
    var tone = DriftTheme.colors.textDim
    if (change.direction == ChangeDirection.Up) {
        tone = accent
    }
    if (change.direction == ChangeDirection.Down) {
        tone = DriftTheme.colors.textMuted
    }
    Row(
        modifier = modifier.padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (change.direction == ChangeDirection.Up) {
            Icon(DriftIcons.TrendUp.outline, contentDescription = null, tint = tone, modifier = Modifier.size(18.dp))
        }
        if (change.direction == ChangeDirection.Down) {
            Icon(DriftIcons.TrendDown.outline, contentDescription = null, tint = tone, modifier = Modifier.size(18.dp))
        }
        Text(text = change.label, style = MaterialTheme.typography.bodyMedium, color = tone)
    }
}

@Composable
private fun StatsRow(recap: Recap, progress: Float, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatBlock(count = recap.totals.plays, progress = progress, label = "plays", modifier = Modifier.weight(1f))
        StatBlock(count = recap.totals.distinctSongs, progress = progress, label = "songs", modifier = Modifier.weight(1f))
        StatBlock(count = recap.totals.distinctArtists, progress = progress, label = "artists", modifier = Modifier.weight(1f))
    }
}

@Composable
private fun StatBlock(count: Int, progress: Float, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(16.dp))
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = (count * progress).roundToInt().toString(),
            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
        )
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = DriftTheme.colors.textDim)
    }
}

@Composable
private fun BusiestDayLine(recap: Recap, locale: Locale, modifier: Modifier = Modifier) {
    val busiestDay = recap.busiestDay
    if (busiestDay == null) {
        return
    }
    val dayLabel = remember(busiestDay) { recapDayLabel(LocalDate.parse(busiestDay.date), locale) }
    Text(
        text = "Busiest day: $dayLabel, ${formatListeningDuration(busiestDay.listeningSeconds)}",
        style = MaterialTheme.typography.bodyMedium,
        color = DriftTheme.colors.textMuted,
        modifier = modifier.padding(top = 16.dp),
    )
}

private fun LazyListScope.songSection(
    songs: List<RecapSong>,
    tracks: List<Track>,
    isExpanded: Boolean,
    accent: Color,
    onToggle: () -> Unit,
) {
    if (songs.isEmpty()) {
        return
    }
    item(key = "songs-header") { SectionHeader(title = "Top songs", modifier = Modifier.padding(top = 16.dp)) }
    val topSeconds = songs.first().listeningSeconds
    itemsIndexed(songs.take(visibleRowCount(songs.size, isExpanded)), key = { _, song -> "song-${song.track.videoId}" }) { index, song ->
        val playerController = LocalAppContainer.current.playerController
        Column(modifier = Modifier.animateItem()) {
            TrackRow(
                track = song.track,
                trackNumber = index + 1,
                subtitle = songSubtitle(song),
                onClick = {
                    playerController.playOrToggle(
                        track = song.track,
                        tracks = tracks,
                        startIndex = index,
                        context = RECAP_CONTEXT,
                    )
                },
            )
            ShareBar(share = shareOfTop(song.listeningSeconds, topSeconds), rank = index + 1, accent = accent)
        }
    }
    showMoreItem("songs-more", songs.size, isExpanded, onToggle)
}

private fun songSubtitle(song: RecapSong): String {
    val parts = mutableListOf<String>()
    if (song.track.artistNames.isNotEmpty()) {
        parts.add(song.track.artistNames)
    }
    parts.add(formatListeningDuration(song.listeningSeconds))
    parts.add(formatPlayCount(song.playCount))
    return parts.joinToString(" • ")
}

private fun LazyListScope.artistSection(
    artists: List<RecapArtist>,
    isExpanded: Boolean,
    accent: Color,
    onToggle: () -> Unit,
) {
    if (artists.isEmpty()) {
        return
    }
    item(key = "artists-header") { SectionHeader(title = "Top artists", modifier = Modifier.padding(top = 16.dp)) }
    val topSeconds = artists.first().listeningSeconds
    itemsIndexed(artists.take(visibleRowCount(artists.size, isExpanded)), key = { index, artist -> "artist-$index-${artist.artist.name}" }) { index, artist ->
        val navController = LocalNavController.current
        var onClick: (() -> Unit)? = null
        if (artist.artist.id.isNotEmpty()) {
            onClick = { navController.openArtist(artist.artist.id) }
        }
        RecapEntityRow(
            rank = index + 1,
            thumbnails = artist.thumbnails,
            isCircle = true,
            title = artist.artist.name,
            subtitle = "${formatListeningDuration(artist.listeningSeconds)} • ${formatPlayCount(artist.playCount)}",
            share = shareOfTop(artist.listeningSeconds, topSeconds),
            accent = accent,
            onClick = onClick,
            modifier = Modifier.animateItem(),
        )
    }
    showMoreItem("artists-more", artists.size, isExpanded, onToggle)
}

private fun LazyListScope.albumSection(
    albums: List<RecapAlbum>,
    isExpanded: Boolean,
    accent: Color,
    onToggle: () -> Unit,
) {
    if (albums.isEmpty()) {
        return
    }
    item(key = "albums-header") { SectionHeader(title = "Top albums", modifier = Modifier.padding(top = 16.dp)) }
    val topSeconds = albums.first().listeningSeconds
    itemsIndexed(albums.take(visibleRowCount(albums.size, isExpanded)), key = { _, album -> "album-${album.album.id}" }) { index, album ->
        val navController = LocalNavController.current
        RecapEntityRow(
            rank = index + 1,
            thumbnails = album.thumbnails,
            isCircle = false,
            title = album.album.name,
            subtitle = albumSubtitle(album),
            share = shareOfTop(album.listeningSeconds, topSeconds),
            accent = accent,
            onClick = { navController.openAlbum(album.album.id) },
            modifier = Modifier.animateItem(),
        )
    }
    showMoreItem("albums-more", albums.size, isExpanded, onToggle)
}

private fun albumSubtitle(album: RecapAlbum): String {
    val parts = mutableListOf<String>()
    if (album.artistNames.isNotEmpty()) {
        parts.add(album.artistNames)
    }
    parts.add(formatListeningDuration(album.listeningSeconds))
    parts.add(formatPlayCount(album.playCount))
    return parts.joinToString(" • ")
}

private fun LazyListScope.showMoreItem(key: String, total: Int, isExpanded: Boolean, onToggle: () -> Unit) {
    if (total <= COLLAPSED_ROW_COUNT) {
        return
    }
    item(key = key) {
        var label = "Show more"
        if (isExpanded) {
            label = "Show less"
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = DriftTheme.colors.textMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .animateItem()
                .fillMaxWidth()
                .pressScaleClickable(onClick = onToggle)
                .padding(vertical = 12.dp),
        )
    }
}

@Composable
private fun RecapEntityRow(
    rank: Int,
    thumbnails: List<Thumbnail>,
    isCircle: Boolean,
    title: String,
    subtitle: String,
    share: Float,
    accent: Color,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var clickable = Modifier.fillMaxWidth()
    if (onClick != null) {
        clickable = clickable.pressScaleClickable(onClick = onClick)
    }
    Column(modifier = modifier) {
        Row(
            modifier = clickable.padding(start = 16.dp, end = 16.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(modifier = Modifier.width(RANK_WIDTH), contentAlignment = Alignment.Center) {
                Text(text = rank.toString(), style = MaterialTheme.typography.bodyMedium, color = DriftTheme.colors.textDim)
            }
            Cover(thumbnails = thumbnails, size = ROW_COVER_SIZE, circle = isCircle)
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = DriftTheme.colors.textDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        ShareBar(share = share, rank = rank, accent = accent, modifier = Modifier.padding(top = 4.dp))
    }
}

/** A thin bar under a row showing its listening time against the top row; it grows in once the row shows. */
@Composable
private fun ShareBar(share: Float, rank: Int, accent: Color, modifier: Modifier = Modifier) {
    var isShown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { isShown = true }
    var target = 0f
    if (isShown) {
        target = share
    }
    val grown by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(BAR_GROW_MS, delayMillis = rank * BAR_STAGGER_MS, easing = EmphasizedEasing),
        label = "shareBar",
    )
    Box(
        modifier = modifier
            .padding(start = ROW_TEXT_START, end = 16.dp, bottom = 8.dp)
            .fillMaxWidth()
            .height(3.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.08f)),
    ) {
        Box(modifier = Modifier.fillMaxWidth(grown).fillMaxHeight().background(accent))
    }
}

@Composable
private fun EmptyRecap(period: RecapPeriod, plays: Int, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(DriftIcons.Chart.outline, contentDescription = null, tint = DriftTheme.colors.textDim, modifier = Modifier.size(32.dp))
        Text(
            text = emptyRecapMessage(period, plays),
            style = MaterialTheme.typography.bodyMedium,
            color = DriftTheme.colors.textDim,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}
