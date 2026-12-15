package dev.letsmoe.drift.releases

import android.util.Log
import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.NewRelease
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "DriftReleases"

/**
 * The new releases feed shared by Home, the releases page and the Library row. The core owns the
 * releases and refreshes them in the background; this class mirrors the list and reloads it when
 * the core says it found something.
 */
class ReleasesState(
    private val core: DriftCore,
    private val scope: CoroutineScope,
) {
    private val mutableReleases = MutableStateFlow<List<NewRelease>>(emptyList())

    /** The new releases, newest first. */
    val releases: StateFlow<List<NewRelease>> = mutableReleases.asStateFlow()

    private val mutableIsRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = mutableIsRefreshing.asStateFlow()

    private val mutableOpenPageRequested = MutableStateFlow(false)

    /** True after a notification asked for the releases page; the app shell opens it and calls [pageOpened]. */
    val openPageRequested: StateFlow<Boolean> = mutableOpenPageRequested.asStateFlow()

    fun start() {
        core.listenToNewReleases { scope.launch { reload() } }
        scope.launch { reload() }
    }

    /** Reads the list from the core; a failure keeps the list on screen. */
    suspend fun reload() {
        try {
            mutableReleases.value = core.newReleases()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Log.w(TAG, "could not read the new releases", error)
        }
    }

    /** Reads the artists' pages now (pull to refresh); being offline keeps the list as it is. */
    fun refresh() {
        if (mutableIsRefreshing.value) {
            return
        }
        mutableIsRefreshing.value = true
        scope.launch {
            try {
                core.refreshNewReleases()
                reload()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Log.i(TAG, "refresh failed: ${error.message}")
            } finally {
                mutableIsRefreshing.value = false
            }
        }
    }

    fun markSeen(release: NewRelease) {
        if (release.seen) {
            return
        }
        mutableReleases.update { releases ->
            releases.map { candidate -> markedSeenIf(candidate, release.id) }
        }
        scope.launch {
            try {
                core.markNewReleasesSeen(listOf(release.id))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Log.w(TAG, "could not mark ${release.id} seen", error)
            }
        }
    }

    fun markAllSeen() {
        mutableReleases.update { releases -> releases.map { release -> release.copy(seen = true) } }
        scope.launch {
            try {
                core.markAllNewReleasesSeen()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Log.w(TAG, "could not mark the releases seen", error)
            }
        }
    }

    /**
     * Called as the notification setting turns on: what is unseen right now was not announced and
     * stays quiet, so only releases found from then on raise a notification.
     */
    fun holdBackExistingAnnouncements() {
        scope.launch {
            try {
                core.takeReleaseAnnouncements()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Log.w(TAG, "could not hold back the existing releases", error)
            }
        }
    }

    fun requestPage() {
        mutableOpenPageRequested.value = true
    }

    fun pageOpened() {
        mutableOpenPageRequested.value = false
    }

    private fun markedSeenIf(candidate: NewRelease, id: String): NewRelease {
        if (candidate.id == id) {
            return candidate.copy(seen = true)
        }
        return candidate
    }
}
