package dev.letsmoe.drift.ui.screens.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.Item
import dev.letsmoe.drift.core.model.LyricMatch
import dev.letsmoe.drift.core.model.Shelf
import dev.letsmoe.drift.ui.describeError
import dev.letsmoe.drift.ui.screens.home.isPodcastShelf
import dev.letsmoe.drift.vibe.offersVibeMix
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface SearchState {
    data object Idle : SearchState

    data object Loading : SearchState

    data class Failed(val message: String) : SearchState

    data class Done(val shelves: List<Shelf>) : SearchState
}

/** What the Lyrics filter shows: songs found by a remembered line of their lyrics. */
sealed interface LyricSearchState {
    /** Not searched yet for the submitted query. */
    data object Idle : LyricSearchState

    data object Loading : LyricSearchState

    data class Failed(val message: String) : LyricSearchState

    data class Done(val matches: List<LyricMatch>) : LyricSearchState
}

/** The filter chip that swaps the shelves for a lyrics search; no returned shelf has this title. */
const val LYRICS_FILTER = "Lyrics"

private const val SUGGESTION_DEBOUNCE_MS = 250L
private const val RECENT_SEARCH_LIMIT = 10
private const val TOP_RESULT_TITLE = "Top result"
private const val SONGS_TITLE = "Songs"

/**
 * Search: the field text, debounced suggestions, recent searches and the results of the last
 * submitted query. Lives with the navigation entry, so it all survives tab switches. With
 * [podcasts] it finds shows and episodes and keeps no recent searches, which hold music queries.
 * The Lyrics filter searches the submitted query as a line of lyrics; [allowLrclib] says whether
 * lrclib.net may supply lyrics for songs YouTube has none for.
 */
class SearchViewModel(
    private val core: DriftCore,
    val podcasts: Boolean,
    private val allowLrclib: () -> Boolean = { false },
) : ViewModel() {
    private val mutableQuery = MutableStateFlow("")
    val query: StateFlow<String> = mutableQuery.asStateFlow()

    /** The query the current [state] belongs to; differs from [query] while the user edits. */
    private val mutableSubmittedQuery = MutableStateFlow("")
    val submittedQuery: StateFlow<String> = mutableSubmittedQuery.asStateFlow()

    private val mutableState = MutableStateFlow<SearchState>(SearchState.Idle)
    val state: StateFlow<SearchState> = mutableState.asStateFlow()

    private val mutableSuggestions = MutableStateFlow<List<String>>(emptyList())
    val suggestions: StateFlow<List<String>> = mutableSuggestions.asStateFlow()

    private val mutableRecentQueries = MutableStateFlow<List<String>>(emptyList())
    val recentQueries: StateFlow<List<String>> = mutableRecentQueries.asStateFlow()

    /** Title of the shelf the results are narrowed to; empty shows everything. */
    private val mutableFilterTitle = MutableStateFlow("")
    val filterTitle: StateFlow<String> = mutableFilterTitle.asStateFlow()

    private val mutableLyricsState = MutableStateFlow<LyricSearchState>(LyricSearchState.Idle)
    val lyricsState: StateFlow<LyricSearchState> = mutableLyricsState.asStateFlow()

    private val mutableVibePhrase = MutableStateFlow<String?>(null)

    /** The typed or submitted text when it reads like a mood to make a mix of; null otherwise. */
    val vibePhrase: StateFlow<String?> = mutableVibePhrase.asStateFlow()

    private var suggestionJob: Job? = null
    private var searchJob: Job? = null
    private var lyricsJob: Job? = null
    private var vibeJob: Job? = null

    init {
        loadRecentQueries()
    }

    fun onQueryChange(text: String) {
        mutableQuery.value = text
        suggestionJob?.cancel()
        if (text.isBlank()) {
            clear()
            return
        }
        suggestionJob = viewModelScope.launch {
            delay(SUGGESTION_DEBOUNCE_MS)
            loadSuggestions(text.trim())
        }
        readVibe(text.trim())
    }

    /** Puts a suggestion into the field without searching, so it can be extended. */
    fun fillIntoField(text: String) {
        onQueryChange(text)
    }

    fun submit(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return
        }
        suggestionJob?.cancel()
        mutableSuggestions.value = emptyList()
        mutableQuery.value = trimmed
        mutableSubmittedQuery.value = trimmed
        mutableFilterTitle.value = ""
        forgetLyricsSearch()
        mutableState.value = SearchState.Loading
        searchJob?.cancel()
        searchJob = viewModelScope.launch { runSearch(trimmed) }
        readVibe(trimmed)
    }

    /** Searches [text] as a line of lyrics; the normal results stay one chip away. */
    fun submitLyrics(text: String) {
        submit(text)
        if (mutableSubmittedQuery.value.isNotEmpty()) {
            selectFilter(LYRICS_FILTER)
        }
    }

    fun retry() {
        submit(mutableSubmittedQuery.value)
    }

    fun retryLyrics() {
        startLyricsSearch()
    }

    /** Back to the recent searches. */
    fun clear() {
        suggestionJob?.cancel()
        searchJob?.cancel()
        mutableQuery.value = ""
        mutableSubmittedQuery.value = ""
        mutableSuggestions.value = emptyList()
        mutableState.value = SearchState.Idle
        mutableFilterTitle.value = ""
        forgetLyricsSearch()
        forgetVibe()
        loadRecentQueries()
    }

    private fun forgetVibe() {
        vibeJob?.cancel()
        mutableVibePhrase.value = null
    }

    /**
     * Asks the core, which needs no network for it, whether [text] holds a word of its vocabulary,
     * and offers a mix when it does. A text typed past that point drops the offer at once.
     */
    private fun readVibe(text: String) {
        vibeJob?.cancel()
        if (podcasts) {
            return
        }
        if (mutableVibePhrase.value != text) {
            mutableVibePhrase.value = null
        }
        vibeJob = viewModelScope.launch {
            try {
                val vibe = core.vibeInterpret(text)
                if (offersVibeMix(text, vibe.known.size)) {
                    mutableVibePhrase.value = text
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                mutableVibePhrase.value = null
            }
        }
    }

    fun selectFilter(title: String) {
        mutableFilterTitle.value = title
        if (title == LYRICS_FILTER && mutableLyricsState.value == LyricSearchState.Idle) {
            startLyricsSearch()
        }
    }

    private fun forgetLyricsSearch() {
        lyricsJob?.cancel()
        mutableLyricsState.value = LyricSearchState.Idle
    }

    private fun startLyricsSearch() {
        val query = mutableSubmittedQuery.value
        if (query.isEmpty()) {
            return
        }
        mutableLyricsState.value = LyricSearchState.Loading
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch { runLyricsSearch(query) }
    }

    private suspend fun runLyricsSearch(query: String) {
        try {
            mutableLyricsState.value = LyricSearchState.Done(core.searchLyrics(query, allowLrclib()))
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            mutableLyricsState.value = LyricSearchState.Failed(describeError(error))
        }
    }

    fun clearRecentQueries() {
        viewModelScope.launch {
            try {
                core.clearSearches()
                mutableRecentQueries.value = emptyList()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                mutableRecentQueries.value = emptyList()
            }
        }
    }

    // Suggestions are a convenience; the field keeps working without them.
    private suspend fun loadSuggestions(text: String) {
        try {
            mutableSuggestions.value = core.searchSuggestions(text)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            mutableSuggestions.value = emptyList()
        }
    }

    private suspend fun runSearch(text: String) {
        try {
            mutableState.value = SearchState.Done(searchShelves(text))
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            mutableState.value = SearchState.Failed(describeError(error))
        }
    }

    // Music search leaves out the few podcasts YouTube mixes in; the Podcasts tab has its own search.
    private suspend fun searchShelves(text: String): List<Shelf> {
        if (podcasts) {
            return core.searchPodcasts(text).shelves
        }
        return core.search(text).shelves.filterNot { shelf -> shelf.isPodcastShelf() }
    }

    private fun loadRecentQueries() {
        if (podcasts) {
            return
        }
        viewModelScope.launch {
            try {
                mutableRecentQueries.value = core.recentSearches(RECENT_SEARCH_LIMIT)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                mutableRecentQueries.value = emptyList()
            }
        }
    }
}

/** The first top result, or the first item of the first shelf. */
fun List<Shelf>.topResult(): Item? {
    val topShelf = firstOrNull { shelf -> shelf.title == TOP_RESULT_TITLE }
    if (topShelf != null) {
        return topShelf.items.firstOrNull()
    }
    return firstOrNull()?.items?.firstOrNull()
}

/** Shelf titles offered as filter chips (everything except the top result). */
fun List<Shelf>.filterTitles(): List<String> =
    map { shelf -> shelf.title }.filter { title -> title != TOP_RESULT_TITLE && title.isNotEmpty() }

/** The shelves shown as lists below the top result. */
fun List<Shelf>.listShelves(): List<Shelf> = filter { shelf -> shelf.title != TOP_RESULT_TITLE && shelf.items.isNotEmpty() }

fun isSongsShelf(shelf: Shelf): Boolean = shelf.title == SONGS_TITLE
