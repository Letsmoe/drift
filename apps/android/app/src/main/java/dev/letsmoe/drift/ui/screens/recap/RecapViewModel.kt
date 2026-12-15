package dev.letsmoe.drift.ui.screens.recap

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.Recap
import dev.letsmoe.drift.core.model.RecapPeriod
import dev.letsmoe.drift.ui.describeError
import dev.letsmoe.drift.ui.screens.common.LoadState
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Each top list holds this many rows; the screen shows the first few and expands to all of them. */
const val RECAP_LIST_SIZE = 10

/**
 * The recaps of the week, the month and the year. All three load when the screen opens, so
 * switching between them shows the next one at once and only has to animate.
 */
class RecapViewModel(private val core: DriftCore) : ViewModel() {
    private val mutablePeriod = MutableStateFlow(RecapPeriod.Week)
    val period: StateFlow<RecapPeriod> = mutablePeriod.asStateFlow()

    private val mutableStates = MutableStateFlow(
        RecapPeriod.entries.associateWith<RecapPeriod, LoadState<Recap>> { LoadState.Loading },
    )
    val states: StateFlow<Map<RecapPeriod, LoadState<Recap>>> = mutableStates.asStateFlow()

    init {
        RecapPeriod.entries.forEach { period -> load(period) }
    }

    fun select(period: RecapPeriod) {
        mutablePeriod.value = period
    }

    fun retry(period: RecapPeriod) {
        publish(period, LoadState.Loading)
        load(period)
    }

    private fun load(period: RecapPeriod) {
        viewModelScope.launch {
            try {
                val recap = core.recap(period, ZoneId.systemDefault().id, RECAP_LIST_SIZE)
                publish(period, LoadState.Content(recap))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Log.w("RecapViewModel", "recap of the ${period.wireName} failed", error)
                publish(period, LoadState.Error(describeError(error)))
            }
        }
    }

    private fun publish(period: RecapPeriod, state: LoadState<Recap>) {
        mutableStates.update { states -> states + (period to state) }
    }
}
