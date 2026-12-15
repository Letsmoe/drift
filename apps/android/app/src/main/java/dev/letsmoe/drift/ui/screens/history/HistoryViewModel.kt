package dev.letsmoe.drift.ui.screens.history

import androidx.lifecycle.viewModelScope
import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.HistoryEntry
import dev.letsmoe.drift.core.model.HistoryPage
import dev.letsmoe.drift.ui.screens.common.ContinuationPage
import dev.letsmoe.drift.ui.screens.common.ContinuationPager
import dev.letsmoe.drift.ui.screens.common.RemoteViewModel

private const val PAGE_SIZE = 50

/** The listening history: the first page loads with the screen, older pages follow as the list scrolls. */
class HistoryViewModel(private val core: DriftCore) :
    RemoteViewModel<HistoryPage>({ core.history(cursor = "", limit = PAGE_SIZE) }) {

    /** Every loaded entry, newest first. The pager's token is the core's history cursor. */
    val entryPager = ContinuationPager<HistoryEntry>(viewModelScope) { cursor -> fetchOlderEntries(cursor) }

    override fun onLoaded(data: HistoryPage) {
        entryPager.reset(data.entries, data.cursor)
    }

    private suspend fun fetchOlderEntries(cursor: String): ContinuationPage<HistoryEntry> {
        val page = core.history(cursor = cursor, limit = PAGE_SIZE)
        return ContinuationPage(page.entries, page.cursor)
    }
}
