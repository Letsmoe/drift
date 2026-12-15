package dev.letsmoe.drift.recommendations

import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.Artist
import dev.letsmoe.drift.core.model.HiddenItems
import dev.letsmoe.drift.core.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The songs and artists the user hid. Screens read [items] to take hidden tracks off the screen,
 * dim them where they stay, and list them on the Hidden page. A change shows at once and rolls
 * back when the core rejects it; the core drops hidden songs from recommendations, skips them in
 * the queue and removes the upcoming suggestions itself.
 */
class HiddenState(
    private val core: DriftCore,
    private val scope: CoroutineScope,
) {
    private val mutableItems = MutableStateFlow(HiddenItems())
    val items: StateFlow<HiddenItems> = mutableItems.asStateFlow()

    private val mutableErrorMessage = MutableStateFlow("")
    val errorMessage: StateFlow<String> = mutableErrorMessage.asStateFlow()

    // Changes reach the core one after the other.
    private val changeLock = Mutex()
    private var pendingChanges = 0

    fun load() {
        scope.launch {
            try {
                mutableItems.value = core.hiddenItems()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                mutableErrorMessage.value = describe(error)
            }
        }
    }

    fun hideSong(track: Track) {
        change(update = { current -> current.withSong(track) }, store = { core.hideSong(track) })
    }

    fun unhideSong(videoId: String) {
        change(update = { current -> current.withoutSong(videoId) }, store = { core.unhideSong(videoId) })
    }

    fun hideArtist(artist: Artist) {
        change(
            update = { current -> current.withArtist(artist.id, artist.name) },
            store = { core.hideArtist(artist.id, artist.name) },
        )
    }

    fun unhideArtist(artistId: String) {
        change(update = { current -> current.withoutArtist(artistId) }, store = { core.unhideArtist(artistId) })
    }

    private fun change(update: (HiddenItems) -> HiddenItems, store: suspend () -> Unit) {
        val previous = mutableItems.value
        val next = update(previous)
        if (next == previous) {
            return
        }
        mutableItems.value = next
        mutableErrorMessage.value = ""
        pendingChanges += 1
        scope.launch { storeOrRollBack(previous, next, store) }
    }

    private suspend fun storeOrRollBack(previous: HiddenItems, next: HiddenItems, store: suspend () -> Unit) {
        changeLock.withLock {
            try {
                store()
            } catch (cancellation: CancellationException) {
                pendingChanges -= 1
                throw cancellation
            } catch (error: Exception) {
                pendingChanges -= 1
                mutableErrorMessage.value = describe(error)
                if (mutableItems.value == next) {
                    mutableItems.value = previous
                }
                return@withLock
            }
            pendingChanges -= 1
            refreshWhenIdle()
        }
    }

    // The core knows the cached metadata of a hidden song; once the last change is stored the list is read back from it.
    private suspend fun refreshWhenIdle() {
        if (pendingChanges > 0) {
            return
        }
        try {
            mutableItems.value = core.hiddenItems()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            mutableErrorMessage.value = describe(error)
        }
    }

    private fun describe(error: Exception): String = error.message ?: error.javaClass.simpleName
}
