package dev.letsmoe.drift.ui.screens.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.core.model.Shelf
import dev.letsmoe.drift.search.offersLyricsHint
import dev.letsmoe.drift.search.offersVibeExamples
import dev.letsmoe.drift.ui.LocalBottomOverlayPadding
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.appViewModel
import dev.letsmoe.drift.ui.components.ErrorState
import dev.letsmoe.drift.ui.components.LoadingState
import dev.letsmoe.drift.ui.components.SearchPill
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.openVibe
import dev.letsmoe.drift.ui.theme.DriftTheme

/** With [addsToJam], tapping a song adds it to the jam instead of playing it. */
@Composable
fun SearchScreen(podcasts: Boolean, addsToJam: Boolean, modifier: Modifier = Modifier) {
    CompositionLocalProvider(LocalSearchAddsToJam provides addsToJam) {
        SearchPage(podcasts = podcasts, addsToJam = addsToJam, modifier = modifier)
    }
}

@Composable
private fun SearchPage(podcasts: Boolean, addsToJam: Boolean, modifier: Modifier) {
    val viewModel = appViewModel { container ->
        SearchViewModel(container.core, podcasts) { container.settings.allowLrclibLyrics.value }
    }
    val query by viewModel.query.collectAsStateWithLifecycle()
    val submittedQuery by viewModel.submittedQuery.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val navController = LocalNavController.current
    val fieldFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    // Opening search is asking to type; a query kept from before is left alone.
    LaunchedEffect(Unit) {
        if (query.isEmpty()) {
            fieldFocus.requestFocus()
        }
    }

    // Back first returns to the recent searches; only then does it leave the page.
    BackHandler(enabled = query.isNotEmpty()) {
        focusManager.clearFocus()
        viewModel.clear()
    }

    Column(modifier = modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            modifier = Modifier.padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { navController.popBackStack() }) {
                Icon(DriftIcons.Back.outline, contentDescription = "Back")
            }
            SearchPill(
                value = query,
                onValueChange = viewModel::onQueryChange,
                onSearch = { text ->
                    focusManager.clearFocus()
                    viewModel.submit(text)
                },
                placeholder = searchPlaceholder(podcasts),
                modifier = Modifier.weight(1f),
                fieldModifier = Modifier.focusRequester(fieldFocus),
            )
        }
        if (addsToJam) {
            AddToJamBanner(onDone = { navController.popBackStack() })
        }
        SearchBody(
            viewModel = viewModel,
            query = query,
            submittedQuery = submittedQuery,
            state = state,
            onFocusField = {
                fieldFocus.requestFocus()
                keyboard?.show()
            },
        )
    }
}

private fun searchPlaceholder(podcasts: Boolean): String {
    if (podcasts) {
        return "Shows and episodes"
    }
    return "Songs, albums, artists"
}

private fun emptySearchHint(podcasts: Boolean): String {
    if (podcasts) {
        return "Search for podcast shows and episodes."
    }
    return "Search for songs, albums, artists and more."
}

@Composable
private fun SearchBody(
    viewModel: SearchViewModel,
    query: String,
    submittedQuery: String,
    state: SearchState,
    onFocusField: () -> Unit,
) {
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val recentQueries by viewModel.recentQueries.collectAsStateWithLifecycle()
    val filterTitle by viewModel.filterTitle.collectAsStateWithLifecycle()
    val vibePhrase by viewModel.vibePhrase.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val navController = LocalNavController.current
    val isEditing = query.isNotBlank() && query.trim() != submittedQuery
    // A jam search picks songs to add, so it has no mixes to offer.
    val addsToJam = LocalSearchAddsToJam.current
    val offeredPhrase = vibePhrase.takeUnless { addsToJam }

    val submit: (String) -> Unit = { text ->
        focusManager.clearFocus()
        viewModel.submit(text)
    }

    if (query.isNotBlank() && !isEditing) {
        var vibe: VibeResultsContent? = null
        if (offeredPhrase != null) {
            vibe = VibeResultsContent(phrase = offeredPhrase, onOpen = { navController.openVibe(offeredPhrase) })
        }
        ResultsBody(state = state, viewModel = viewModel, query = submittedQuery, filterTitle = filterTitle, vibe = vibe)
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = LocalBottomOverlayPadding.current),
    ) {
        if (isEditing) {
            if (offeredPhrase != null) {
                item(key = "vibe-suggestion") {
                    VibeSearchRow(
                        phrase = offeredPhrase,
                        onClick = {
                            focusManager.clearFocus()
                            navController.openVibe(offeredPhrase)
                        },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            if (!viewModel.podcasts && looksLikeLyricLine(query)) {
                item(key = "lyric-suggestion") {
                    LyricSearchRow(
                        query = query,
                        onClick = {
                            focusManager.clearFocus()
                            viewModel.submitLyrics(query)
                        },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            suggestionRows(suggestions, onSearch = submit, onFillIntoField = viewModel::fillIntoField)
            return@LazyColumn
        }
        if (offersVibeExamples(podcasts = viewModel.podcasts, addsToJam = addsToJam)) {
            vibeExamples(onPick = navController::openVibe)
        }
        if (offersLyricsHint(podcasts = viewModel.podcasts)) {
            lyricsHint(onClick = onFocusField)
        }
        recentSearches(
            recentQueries,
            emptyHint = emptySearchHint(viewModel.podcasts),
            onSearch = submit,
            onClearAll = viewModel::clearRecentQueries,
        )
    }
}

@Composable
private fun ResultsBody(
    state: SearchState,
    viewModel: SearchViewModel,
    query: String,
    filterTitle: String,
    vibe: VibeResultsContent?,
) {
    // One list serves the shelves and the Lyrics filter, so the chips stay put when switching.
    val lyricsOpen = filterTitle == LYRICS_FILTER && !viewModel.podcasts
    if (lyricsOpen || state is SearchState.Done) {
        ResultsList(shelves = shelvesOf(state), viewModel = viewModel, query = query, filterTitle = filterTitle, vibe = vibe)
        return
    }
    when (state) {
        SearchState.Idle, SearchState.Loading -> LoadingState()
        is SearchState.Failed -> ErrorState(message = state.message, onRetry = viewModel::retry)
        is SearchState.Done -> Unit
    }
}

private fun shelvesOf(state: SearchState): List<Shelf> {
    if (state is SearchState.Done) {
        return state.shelves
    }
    return emptyList()
}

@Composable
private fun ResultsList(
    shelves: List<Shelf>,
    viewModel: SearchViewModel,
    query: String,
    filterTitle: String,
    vibe: VibeResultsContent?,
) {
    val lyricsState by viewModel.lyricsState.collectAsStateWithLifecycle()
    val lyricsOpen = filterTitle == LYRICS_FILTER && !viewModel.podcasts
    if (shelves.isEmpty() && !lyricsOpen) {
        NoResults(query)
        return
    }
    var lyrics: LyricsResultsContent? = null
    if (!viewModel.podcasts) {
        lyrics = LyricsResultsContent(
            state = lyricsState,
            onRetry = viewModel::retryLyrics,
            onSearchLyrics = { viewModel.selectFilter(LYRICS_FILTER) },
        )
    }
    val content = SearchResultsContent(shelves, query, filterTitle, viewModel::selectFilter, lyrics, vibe)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = LocalBottomOverlayPadding.current),
    ) {
        searchResults(content)
    }
}

@Composable
private fun NoResults(query: String) {
    Box(modifier = Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) {
        Text(
            text = "No results found for \"$query\".",
            style = MaterialTheme.typography.bodyMedium,
            color = DriftTheme.colors.textDim,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(32.dp),
        )
    }
}
