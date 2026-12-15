package dev.letsmoe.drift.importing

import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.IMPORT_CANCELLED_MESSAGE
import dev.letsmoe.drift.core.ImportEventListener
import dev.letsmoe.drift.core.model.ImportProgress
import dev.letsmoe.drift.core.model.ImportResult
import dev.letsmoe.drift.core.model.ImportSourceKind
import dev.letsmoe.drift.core.model.ImportSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The import flow: choose a source, pick what to import, watch it run, read the summary. It
 * outlives its screen, so an import keeps reporting while the screen is closed. The core runs
 * one import at a time, and so does this.
 */
class ImportController(
    private val core: DriftCore,
    private val fileStore: ImportFileStore,
    private val keepAlive: ImportKeepAlive,
    private val browserSession: YouTubeBrowserSession,
    private val scope: CoroutineScope,
    private val onLibraryChanged: suspend () -> Unit,
) {
    private val mutableState = MutableStateFlow(ImportState())
    val state: StateFlow<ImportState> = mutableState.asStateFlow()

    private var location = ""
    private var copiedFilePath: String? = null
    private var loadJob: Job? = null
    private var rejectedCookieHeader = ""

    init {
        scope.launch { fileStore.deleteAll() }
        refreshAccount()
    }

    /** Reads the stored YouTube Music sign-in; it makes no network request. */
    fun refreshAccount() {
        scope.launch {
            try {
                val account = core.youTubeAccount()
                mutableState.update { it.copy(account = account) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                // Without a readable account the screens simply offer the sign-in.
            }
        }
    }

    /** Opens the sign-in browser on a clean login page. */
    fun openSignIn() {
        if (!canChooseSource()) {
            return
        }
        scope.launch {
            browserSession.clear()
            rejectedCookieHeader = ""
            mutableState.update {
                it.copy(step = ImportStep.SignIn, errorMessage = "", signInErrorMessage = "", isCheckingSignIn = false)
            }
        }
    }

    fun closeSignIn() {
        if (mutableState.value.step == ImportStep.SignIn) {
            mutableState.update { it.copy(step = ImportStep.Source, signInErrorMessage = "", isCheckingSignIn = false) }
        }
    }

    /** Call whenever the sign-in browser loaded something: once it holds a YouTube Music session, the core checks it. */
    fun onSignInBrowserChanged() {
        val current = mutableState.value
        if (current.step != ImportStep.SignIn || current.isCheckingSignIn) {
            return
        }
        val cookieHeader = browserSession.cookieHeader()
        if (!holdsYouTubeSession(cookieHeader) || cookieHeader == rejectedCookieHeader) {
            return
        }
        mutableState.update { it.copy(isCheckingSignIn = true, signInErrorMessage = "") }
        scope.launch { signInWith(cookieHeader) }
    }

    fun signOut() {
        scope.launch {
            try {
                core.youTubeSignOut()
                browserSession.clear()
                mutableState.update { it.copy(account = core.youTubeAccount(), errorMessage = "") }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                mutableState.update { it.copy(errorMessage = describe(error)) }
            }
        }
    }

    /** Reads the signed-in account's library and moves on to choosing what to import. */
    fun previewAccount() {
        if (!canChooseSource()) {
            return
        }
        loadJob = scope.launch { loadAccountPreview() }
    }

    /** Re-syncs the whole account library without asking what to import. */
    fun syncNow() {
        if (!canChooseSource()) {
            return
        }
        loadJob = scope.launch {
            loadAccountPreview()
            start()
        }
    }

    /** Reads a public playlist or album link of [service] and moves on to choosing what to import. */
    fun previewLink(service: ImportService, link: String) {
        val trimmedLink = link.trim()
        val linkKind = service.linkKind
        if (trimmedLink.isEmpty() || linkKind == null || !canChooseSource()) {
            return
        }
        loadJob = scope.launch {
            location = trimmedLink
            loadPreview(linkKind) { core.previewImport(linkKind, trimmedLink) }
        }
    }

    /** Reads a picked export file of [service]; [documentReference] is what [ImportFileStore] resolves. */
    fun previewFile(service: ImportService, documentReference: String) {
        if (!canChooseSource()) {
            return
        }
        loadJob = scope.launch {
            val fileKind = service.fileKind
            mutableState.update { it.copy(step = ImportStep.Loading, errorMessage = "") }
            deleteCopiedFile()
            val path = copyPickedFile(fileKind, documentReference) ?: return@launch
            location = path
            copiedFilePath = path
            loadPreview(fileKind) { core.previewImport(fileKind, path) }
        }
    }

    fun setIncludeLiked(included: Boolean) = mutableState.update { it.copy(includeLiked = included) }

    fun setIncludeAlbums(included: Boolean) = mutableState.update { it.copy(includeAlbums = included) }

    fun setIncludeArtists(included: Boolean) = mutableState.update { it.copy(includeArtists = included) }

    fun setIncludeShows(included: Boolean) = mutableState.update { it.copy(includeShows = included) }

    fun setIncludePlays(included: Boolean) = mutableState.update { it.copy(includePlays = included) }

    /** [limit] is how many of the most played songs to match; 0 means all. */
    fun setPlayTrackLimit(limit: Int) = mutableState.update { it.copy(playTrackLimit = limit) }

    fun togglePlaylist(key: String) {
        mutableState.update { current ->
            if (key in current.selectedPlaylistKeys) {
                current.copy(selectedPlaylistKeys = current.selectedPlaylistKeys - key)
            } else {
                current.copy(selectedPlaylistKeys = current.selectedPlaylistKeys + key)
            }
        }
    }

    fun toggleAllPlaylists() {
        mutableState.update { current ->
            val playlists = current.summary?.playlists.orEmpty()
            if (current.selectedPlaylistKeys.size == playlists.size) {
                current.copy(selectedPlaylistKeys = emptySet())
            } else {
                current.copy(selectedPlaylistKeys = playlists.map { it.key }.toSet())
            }
        }
    }

    fun start() {
        val current = mutableState.value
        if (current.step != ImportStep.Preview || !current.canStart) {
            return
        }
        mutableState.update {
            it.copy(step = ImportStep.Running, progress = null, errorMessage = "", wasCancelled = false)
        }
        keepAlive.start()
        scope.launch { runImport(current) }
    }

    fun cancel() {
        scope.launch { core.cancelImport() }
    }

    /** Back to choosing a source. Does nothing while an import runs. */
    fun restart() {
        if (mutableState.value.step == ImportStep.Running) {
            return
        }
        loadJob?.cancel()
        scope.launch { deleteCopiedFile() }
        mutableState.value = ImportState(account = mutableState.value.account)
    }

    /** Clears a finished import's summary once it has been read. */
    fun dismissFinished() {
        if (mutableState.value.step == ImportStep.Done) {
            restart()
        }
    }

    private fun canChooseSource(): Boolean {
        val step = mutableState.value.step
        return step == ImportStep.Source || step == ImportStep.Preview
    }

    private suspend fun signInWith(cookieHeader: String) {
        try {
            val account = core.youTubeSignIn(cookieHeader)
            // The core keeps the session now; the browser's copy is not needed any more.
            browserSession.clear()
            mutableState.update {
                it.copy(step = ImportStep.Source, account = account, isCheckingSignIn = false, signInErrorMessage = "")
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            rejectedCookieHeader = cookieHeader
            mutableState.update { it.copy(isCheckingSignIn = false, signInErrorMessage = describe(error)) }
        }
    }

    private suspend fun runImport(current: ImportState) {
        try {
            if (current.isAccountSource) {
                core.youTubeImport(current.toOptions(), eventListener)
            } else {
                core.startImport(current.sourceKind, location, current.toOptions(), eventListener)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            fail(describe(error))
        }
    }

    private suspend fun loadAccountPreview() {
        location = ""
        loadPreview(ImportSourceKind.YouTubeAccount) { core.youTubePreview() }
    }

    private suspend fun copyPickedFile(sourceKind: ImportSourceKind, documentReference: String): String? {
        try {
            return fileStore.copyIntoWorkspace(documentReference)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            returnToSource(sourceKind, describe(error))
            return null
        }
    }

    private suspend fun loadPreview(sourceKind: ImportSourceKind, load: suspend () -> ImportSummary) {
        mutableState.update { it.copy(step = ImportStep.Loading, errorMessage = "") }
        try {
            val summary = load()
            mutableState.value = ImportState(
                step = ImportStep.Preview,
                sourceKind = sourceKind,
                summary = summary,
                includeLiked = summary.liked > 0,
                includeAlbums = summary.albums > 0,
                includeArtists = summary.artists > 0,
                includeShows = summary.shows > 0,
                includePlays = summary.plays > 0,
                playTrackLimit = ImportState.initialPlayLimit(summary.playTracks),
                selectedPlaylistKeys = summary.playlists.map { it.key }.toSet(),
                account = mutableState.value.account,
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            returnToSource(sourceKind, describe(error))
        }
    }

    private suspend fun returnToSource(sourceKind: ImportSourceKind, message: String) {
        deleteCopiedFile()
        mutableState.value = ImportState(
            sourceKind = sourceKind,
            errorMessage = message,
            account = mutableState.value.account,
        )
    }

    private suspend fun deleteCopiedFile() {
        val path = copiedFilePath ?: return
        copiedFilePath = null
        fileStore.delete(path)
    }

    private fun describe(error: Exception): String = error.message ?: error.javaClass.simpleName

    private val eventListener = object : ImportEventListener {
        override fun onProgress(progress: ImportProgress) {
            mutableState.update { it.copy(progress = progress) }
        }

        override fun onFinished(result: ImportResult) {
            finish(result)
        }

        override fun onFailed(message: String) {
            fail(message)
        }
    }

    private fun finish(result: ImportResult) {
        keepAlive.stop()
        scope.launch {
            deleteCopiedFile()
            mutableState.update { it.copy(step = ImportStep.Done, result = result, progress = null) }
            refreshAccount()
            onLibraryChanged()
        }
    }

    // A failed or cancelled import goes back to the preview, so it can be retried with the same file.
    private fun fail(message: String) {
        keepAlive.stop()
        if (message == IMPORT_CANCELLED_MESSAGE) {
            mutableState.update { it.copy(step = ImportStep.Preview, progress = null, wasCancelled = true) }
            return
        }
        mutableState.update {
            it.copy(step = ImportStep.Preview, progress = null, wasCancelled = false, errorMessage = message)
        }
    }
}
