package dev.letsmoe.drift.ui.screens.smartplaylist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.SmartCondition
import dev.letsmoe.drift.core.model.SmartConditionKind
import dev.letsmoe.drift.core.model.SmartMatch
import dev.letsmoe.drift.core.model.SmartRules
import dev.letsmoe.drift.core.model.SmartSort
import dev.letsmoe.drift.core.model.SmartTarget
import dev.letsmoe.drift.library.LibraryState
import dev.letsmoe.drift.ui.describeError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val COUNT_DEBOUNCE_MS = 300L
private const val STOP_TIMEOUT_MS = 5_000L

/** Holds the smart playlist being written and counts the songs its rules select as they change. */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SmartPlaylistEditorViewModel(
    private val core: DriftCore,
    val libraryState: LibraryState,
    /** The smart playlist to edit, or null for a new one. */
    private val playlistId: String?,
) : ViewModel() {
    private val mutableDraft = MutableStateFlow(startingDraft())
    val draft: StateFlow<SmartRulesDraft> = mutableDraft.asStateFlow()

    private val mutableIsLoading = MutableStateFlow(playlistId != null)

    /** True while the rules of the playlist being edited are read. */
    val isLoading: StateFlow<Boolean> = mutableIsLoading.asStateFlow()

    private val mutableLoadError = MutableStateFlow("")

    /** Why the playlist could not be read; empty when it could. */
    val loadError: StateFlow<String> = mutableLoadError.asStateFlow()

    /** How many songs the rules select, a moment after the last edit; null while a row is unfinished or the core cannot tell. */
    val matchCount: StateFlow<Int?> =
        mutableDraft
            .map { draft -> rulesToCount(draft) }
            .distinctUntilChanged()
            .debounce(COUNT_DEBOUNCE_MS)
            .mapLatest { rules -> countOrNull(rules) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val isEditing: Boolean
        get() = playlistId != null

    init {
        if (playlistId != null) {
            loadExisting(playlistId)
        }
    }

    private fun startingDraft(): SmartRulesDraft =
        SmartRulesDraft().withAddedCondition(defaultCondition(SmartConditionKind.Liked))

    // An unfinished row would be rejected by the core, so there is nothing to count until it is filled in.
    private fun rulesToCount(draft: SmartRulesDraft): SmartRules? {
        if (!draft.hasOnlyCompleteConditions) {
            return null
        }
        return draft.toRules()
    }

    private suspend fun countOrNull(rules: SmartRules?): Int? {
        if (rules == null) {
            return null
        }
        try {
            return core.countSmartRules(rules)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            return null
        }
    }

    private fun loadExisting(id: String) {
        viewModelScope.launch {
            try {
                val page = core.smartPlaylist(id)
                mutableDraft.value = SmartRulesDraft.from(page.name, page.rules)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                mutableLoadError.value = describeError(error)
            } finally {
                mutableIsLoading.value = false
            }
        }
    }

    fun setName(name: String) {
        mutableDraft.value = mutableDraft.value.copy(name = name)
    }

    fun setMatch(match: SmartMatch) {
        mutableDraft.value = mutableDraft.value.copy(match = match)
    }

    fun setSort(sort: SmartSort) {
        mutableDraft.value = mutableDraft.value.copy(sort = sort)
    }

    fun setLimit(limit: Int) {
        mutableDraft.value = mutableDraft.value.copy(limit = limit)
    }

    fun addCondition(kind: SmartConditionKind) {
        mutableDraft.value = mutableDraft.value.withAddedCondition(defaultCondition(kind, firstPlaylist()))
    }

    fun removeCondition(key: Long) {
        mutableDraft.value = mutableDraft.value.withoutCondition(key)
    }

    fun updateCondition(key: Long, condition: SmartCondition) {
        mutableDraft.value = mutableDraft.value.withCondition(key, condition)
    }

    /** Swaps a row for a fresh condition of another kind, keeping its place in the list. */
    fun changeKind(key: Long, kind: SmartConditionKind) {
        updateCondition(key, defaultCondition(kind, firstPlaylist()))
    }

    private fun firstPlaylist(): SmartTarget? {
        val first = libraryState.playlists.value.firstOrNull() ?: return null
        return SmartTarget(id = first.id, name = first.name)
    }

    /** Stores the playlist and returns its ID. */
    suspend fun save(): String {
        val current = mutableDraft.value
        val existingId = playlistId
        if (existingId == null) {
            return libraryState.createSmartPlaylist(current.name.trim(), current.toRules()).id
        }
        libraryState.updateSmartPlaylist(existingId, current.name.trim(), current.toRules())
        return existingId
    }
}
