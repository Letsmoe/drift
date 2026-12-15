package dev.letsmoe.drift.ui.screens.search

import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.LyricMatch
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.components.EnsureRatings
import dev.letsmoe.drift.ui.components.ErrorState
import dev.letsmoe.drift.ui.components.SectionHeader
import dev.letsmoe.drift.ui.components.Skeleton
import dev.letsmoe.drift.ui.components.TrackRow
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.theme.DriftTheme

private const val ROW_FADE_MS = 280
private const val SKELETON_ROWS = 6
private const val HIGHLIGHT_BACKGROUND_ALPHA = 0.16f
private const val SNIPPET_MAX_LINES = 2

private fun <T> rowFade() = tween<T>(ROW_FADE_MS, easing = EmphasizedEasing)

/** "Search lyrics for “…”": runs the typed or searched text as a remembered line of lyrics. */
@Composable
internal fun LyricSearchRow(query: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .pressScaleClickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            DriftIcons.Lyrics.outline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = "Search lyrics for “${query.trim()}”",
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/** The content of the Lyrics filter: placeholders while searching, then the songs found. */
fun LazyListScope.lyricResults(state: LyricSearchState, query: String, onRetry: () -> Unit) {
    when (state) {
        LyricSearchState.Idle, LyricSearchState.Loading -> lyricPlaceholders()
        is LyricSearchState.Failed -> item(key = "lyrics-failed") {
            ErrorState(message = state.message, onRetry = onRetry, modifier = Modifier.height(240.dp))
        }
        is LyricSearchState.Done -> lyricMatches(state.matches, query)
    }
}

private fun LazyListScope.lyricPlaceholders() {
    items(SKELETON_ROWS, key = { index -> "lyrics-skeleton-$index" }) {
        Row(
            modifier = animateRow().fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Skeleton(modifier = Modifier.size(48.dp))
            Skeleton(modifier = Modifier.weight(1f).height(40.dp))
        }
    }
}

private fun LazyListScope.lyricMatches(matches: List<LyricMatch>, query: String) {
    if (matches.isEmpty()) {
        item(key = "lyrics-empty") { LyricsMessage("No songs found for that line.") }
        return
    }
    val tracks = matches.map { match -> match.track }
    val hits = matches.withSnippets()
    if (hits.isNotEmpty()) {
        item(key = "lyrics-hits-header") { SectionHeader(title = "Lyrics match", modifier = animateRow()) }
        lyricRows(hits, matches, tracks, query)
    }
    val guesses = matches.withoutSnippets()
    if (guesses.isEmpty()) {
        return
    }
    item(key = "lyrics-guesses-header") {
        SectionHeader(
            title = guessesTitle(hasHits = hits.isNotEmpty()),
            modifier = animateRow(),
        )
    }
    if (hits.isEmpty()) {
        item(key = "lyrics-no-hits") {
            LyricsMessage("None of these songs' lyrics hold that line, or their lyrics could not be read.")
        }
    }
    lyricRows(guesses, matches, tracks, query)
}

private fun guessesTitle(hasHits: Boolean): String {
    if (hasHits) {
        return "Also suggested"
    }
    return "Suggested by YouTube Music"
}

private fun LazyListScope.lyricRows(
    shown: List<LyricMatch>,
    all: List<LyricMatch>,
    tracks: List<Track>,
    query: String,
) {
    items(shown.size, key = { index -> "lyrics-${shown[index].track.videoId}-$index" }) { index ->
        val match = shown[index]
        LyricMatchRow(
            match = match,
            queueIndex = all.indexOf(match),
            tracks = tracks,
            query = query,
            modifier = animateRow(),
        )
    }
}

@Composable
private fun LazyItemScope.LyricsMessage(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = DriftTheme.colors.textDim,
        textAlign = TextAlign.Center,
        modifier = animateRow().fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp),
    )
}

/** A song row whose lyric line, when the core found one, sits under the artist in italics with the matched words lit. */
@Composable
private fun LyricMatchRow(match: LyricMatch, queueIndex: Int, tracks: List<Track>, query: String, modifier: Modifier) {
    val playerController = LocalAppContainer.current.playerController
    val track = match.track
    EnsureRatings(listOf(track))
    var detail: (@Composable () -> Unit)? = null
    if (match.hasSnippet) {
        detail = { LyricSnippet(snippet = match.snippet, query = query) }
    }
    if (LocalSearchAddsToJam.current) {
        JamTrackResultRow(track = track, kind = ItemKind.Song, modifier = modifier, detail = detail)
        return
    }
    TrackRow(
        track = track,
        modifier = modifier,
        onClick = { playerController.playOrToggle(track, tracks, queueIndex, "search:lyrics:$query", ItemKind.Song) },
        detail = detail,
    )
}

@Composable
private fun LyricSnippet(snippet: String, query: String) {
    val highlightColor = MaterialTheme.colorScheme.primary
    val text = remember(snippet, query, highlightColor) { highlightedSnippet(snippet, query, highlightColor) }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
        color = DriftTheme.colors.textMuted,
        maxLines = SNIPPET_MAX_LINES,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 2.dp),
    )
}

private fun highlightedSnippet(snippet: String, query: String, color: Color): AnnotatedString {
    val highlight = SpanStyle(
        color = color,
        fontWeight = FontWeight.Medium,
        background = color.copy(alpha = HIGHLIGHT_BACKGROUND_ALPHA),
    )
    return buildAnnotatedString {
        var written = 0
        for (range in highlightRanges(snippet, query)) {
            append(snippet.substring(written, range.start))
            withStyle(highlight) { append(snippet.substring(range.start, range.end)) }
            written = range.end
        }
        append(snippet.substring(written))
    }
}

/** Rows fade in and slide into place as results arrive or the filter changes. */
private fun LazyItemScope.animateRow(): Modifier = Modifier.animateItem(
    fadeInSpec = rowFade(),
    fadeOutSpec = rowFade(),
    placementSpec = rowFade(),
)
