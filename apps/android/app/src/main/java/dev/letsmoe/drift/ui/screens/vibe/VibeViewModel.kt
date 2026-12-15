package dev.letsmoe.drift.ui.screens.vibe

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.Vibe
import dev.letsmoe.drift.core.model.VibeMix
import dev.letsmoe.drift.ui.describeError
import dev.letsmoe.drift.ui.screens.common.LoadState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * One vibe mix for [phrase]. The core reads the phrase at once, so the header can take its name
 * and colours while the mix, which needs the network, is still being built.
 */
class VibeViewModel(private val core: DriftCore, val phrase: String) : ViewModel() {
    private val mutableVibe = MutableStateFlow<Vibe?>(null)

    /** The phrase as the core reads it; null for the first moments. */
    val vibe: StateFlow<Vibe?> = mutableVibe.asStateFlow()

    private val mutableState = MutableStateFlow<LoadState<VibeMix>>(LoadState.Loading)
    val state: StateFlow<LoadState<VibeMix>> = mutableState.asStateFlow()

    private var buildJob: Job? = null

    init {
        interpret()
        build()
    }

    fun retry() {
        mutableState.value = LoadState.Loading
        build()
    }

    private fun interpret() {
        viewModelScope.launch {
            try {
                mutableVibe.value = core.vibeInterpret(phrase)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                // The header falls back to the phrase and a colour drawn from it.
                Log.w("VibeViewModel", "could not read the phrase", error)
                mutableVibe.value = Vibe(phrase = phrase)
            }
        }
    }

    private fun build() {
        buildJob?.cancel()
        buildJob = viewModelScope.launch {
            try {
                mutableState.value = LoadState.Content(core.vibeMix(phrase))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                mutableState.value = LoadState.Error(describeError(error))
            }
        }
    }
}
