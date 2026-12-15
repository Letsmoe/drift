package dev.letsmoe.drift.ui.screens.era

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.era.EraSeedKind
import dev.letsmoe.drift.player.PlayerController
import dev.letsmoe.drift.ui.describeError
import dev.letsmoe.drift.ui.screens.common.LoadState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Starts era radios from one seed, and keeps which decade is being started. */
open class EraStarter(
    private val playerController: PlayerController,
    private val seedKind: EraSeedKind,
    private val seedId: String,
) : ViewModel() {
    private val mutableStartingDecade = MutableStateFlow<Int?>(null)

    /** The decade whose radio is being built; null when none is. */
    val startingDecade: StateFlow<Int?> = mutableStartingDecade.asStateFlow()

    /** Builds and plays the era radio of [decade] for the seed called [seedName]. */
    fun start(seedName: String, decade: Int) {
        if (mutableStartingDecade.value != null) {
            return
        }
        mutableStartingDecade.value = decade
        viewModelScope.launch {
            try {
                playerController.startEraRadio(seedKind, seedId, seedName, decade)
            } finally {
                mutableStartingDecade.value = null
            }
        }
    }
}

/** The artist page's era radio: the decades the artist released in, read when the picker opens. */
class ArtistEraViewModel(
    private val core: DriftCore,
    playerController: PlayerController,
    private val artistId: String,
) : EraStarter(playerController, EraSeedKind.Artist, artistId) {
    private val mutableDecades = MutableStateFlow<LoadState<List<Int>>>(LoadState.Loading)
    val decades: StateFlow<LoadState<List<Int>>> = mutableDecades.asStateFlow()

    private var hasLoaded = false

    /** Reads the decades once; a failure is read again on [retry]. */
    fun load() {
        if (hasLoaded) {
            return
        }
        hasLoaded = true
        viewModelScope.launch {
            try {
                mutableDecades.value = LoadState.Content(core.eraDecades(artistId))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                mutableDecades.value = LoadState.Error(describeError(error))
            }
        }
    }

    fun retry() {
        hasLoaded = false
        mutableDecades.value = LoadState.Loading
        load()
    }
}

/** The genre picker's era radio. */
class GenreEraViewModel(playerController: PlayerController) :
    EraStarter(playerController, EraSeedKind.Genre, seedId = "")
