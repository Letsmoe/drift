package dev.letsmoe.drift.ui.screens.artist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.letsmoe.drift.player.PlayerController
import dev.letsmoe.drift.ui.components.PlayShuffleChoice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Plays all of one artist's songs, and keeps which of the two pills is waiting for the songs. */
class ArtistSongsViewModel(
    private val playerController: PlayerController,
    private val artistId: String,
) : ViewModel() {
    private val mutableBusy = MutableStateFlow<PlayShuffleChoice?>(null)

    /** The pill that was pressed while the songs are read; null when none is. */
    val busy: StateFlow<PlayShuffleChoice?> = mutableBusy.asStateFlow()

    fun play(choice: PlayShuffleChoice) {
        if (mutableBusy.value != null) {
            return
        }
        mutableBusy.value = choice
        viewModelScope.launch {
            try {
                playerController.playArtistSongs(artistId, shuffle = choice == PlayShuffleChoice.Shuffle)
            } finally {
                mutableBusy.value = null
            }
        }
    }
}
