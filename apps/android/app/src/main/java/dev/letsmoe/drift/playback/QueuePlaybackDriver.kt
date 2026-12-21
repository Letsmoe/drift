package dev.letsmoe.drift.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.QueueEntry
import dev.letsmoe.drift.core.model.QueueState
import dev.letsmoe.drift.core.model.QueueStep
import dev.letsmoe.drift.sound.TrackGains
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Seconds into a track after which Previous restarts it instead of going back. */
private const val RESTART_THRESHOLD_MS = 3_000L
private const val PROGRESS_REPORT_INTERVAL_MS = 15_000L

/**
 * Keeps the ExoPlayer in step with the Go queue, which is the single source of truth.
 *
 * This is the only place that loads queue entries into the player: whenever the queue's current
 * entry id changes (UI commands, notification next/previous, autoplay) the new entry is loaded
 * here. Everything else only talks to the core. Mirrors player.svelte.ts.
 */
class QueuePlaybackDriver(
    private val player: ExoPlayer,
    private val core: DriftCore,
    private val events: PlaybackEvents,
    private val scope: CoroutineScope,
    private val sleepTimer: SleepTimer,
    private val gains: TrackGains,
    /** While true the next song is not loaded ahead of time. */
    private val dataSaver: StateFlow<Boolean>,
) {
    private val reporter = PlayReporter(core, scope)
    private var loadedEntryId: Long? = null

    /** The entry whose media item is the player's current one; null until a load has reached the player. */
    private var playerEntryId: Long? = null

    /** The entry queued behind the current media item so the player can run into it gaplessly. */
    private var preparedEntryId: Long? = null

    /** The ended entry while the queue still has to follow a gapless transition; its state is not loaded again. */
    private var advancingFromEntryId: Long? = null
    private var loadJob: Job? = null
    private var hasInitialState = false
    private val restoredPosition = RestoredPosition()
    private val restoreFinished = CompletableDeferred<Unit>()

    /** Set while an end-of-song stop moves the queue on: the next entry is shown, not started. */
    private var restOnNextEntry = false

    /** The entry the player holds paused with no play started; the first play starts the play record. */
    private var pausedEntryId: Long? = null

    /** While the jam's party speaker plays, the schedule drives the player and the queue does not. */
    private var partySuspended = false

    /** Region locked songs skipped since something last played; reset by playback. */
    private var unavailableSkipsInARow = 0

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (!partySuspended && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                handleGaplessTransition()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (!partySuspended && playbackState == Player.STATE_ENDED) {
                scope.launch { trackEnded() }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                unavailableSkipsInARow = 0
            }
            if (!partySuspended && !isPlaying) {
                reportProgress(completed = false)
                rememberPosition()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val failedItem = player.currentMediaItem
            scope.launch { respondToPlayerError(error, failedItem) }
        }
    }

    fun start() {
        player.addListener(playerListener)
        // The saved queue comes back before the first state is read, so it is shown like one that survived an Activity restart.
        scope.launch {
            restoreSavedQueue()
            core.queueState.collect { state -> applyState(state) }
        }
        // A timer that waits for the song to end needs the player to end, so it takes the prepared song away.
        scope.launch { sleepTimer.state.collect { syncPreparedEntry(core.queueState.value) } }
        // Turning data saver on takes the loaded-ahead song away; turning it off brings it back.
        scope.launch { dataSaver.collect { syncPreparedEntry(core.queueState.value) } }
        scope.launch { reportWhilePlaying() }
    }

    /** Returns once the queue of the last run is back (or there was none), so a resumption sees it. */
    suspend fun awaitRestoredQueue() = restoreFinished.await()

    private suspend fun restoreSavedQueue() {
        try {
            val restored = core.restoreQueue()
            val entry = restored.state.currentEntry
            if (restored.restored && entry != null) {
                restoredPosition.remember(entry.id, restored.positionSeconds)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            // Without a saved queue the app simply starts empty.
        } finally {
            restoreFinished.complete(Unit)
        }
    }

    private fun rememberPosition() {
        if (partySuspended) {
            return
        }
        val position = positionToSave(playerEntryId, player.currentPosition)
        if (position == null) {
            return
        }
        scope.launch {
            try {
                core.saveQueuePosition(position.entryId, position.seconds)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // The position is a convenience; the queue itself is saved by the core.
            }
        }
    }

    fun release() {
        reportProgress(completed = false)
        rememberPosition()
        player.removeListener(playerListener)
    }

    /** The party speaker takes the player over: the queue's entries are no longer loaded or advanced here. */
    fun suspendForParty() {
        reportProgress(completed = false)
        loadJob?.cancel()
        partySuspended = true
    }

    /**
     * The party speaker ended. A host's song that is playing carries on under the queue; otherwise the
     * queue's current entry is loaded paused at its start, so the notification stays and play works.
     */
    fun resumeAfterParty(keepPlayingEntryId: Long?) {
        partySuspended = false
        val current = core.queueState.value.currentEntry
        preparedEntryId = null
        advancingFromEntryId = null
        pausedEntryId = null
        val action = ResumePlanner.afterParty(current?.id, keepPlayingEntryId)
        if (action == AfterPartyAction.KeepPlaying && current != null) {
            loadedEntryId = current.id
            playerEntryId = current.id
            syncPreparedEntry(core.queueState.value)
            return
        }
        player.stop()
        player.clearMediaItems()
        playerEntryId = null
        loadedEntryId = null
        if (action == AfterPartyAction.LoadPaused && current != null) {
            loadEntryPaused(current)
        }
    }

    /** Play from the notification, session or UI; loads the entry first when nothing is loaded yet. */
    fun play() {
        val entry = core.queueState.value.currentEntry
        if (entry == null) {
            player.play()
            return
        }
        val action = ResumePlanner.playAction(
            entryId = entry.id,
            loadedEntryId = loadedEntryId,
            pausedEntryId = pausedEntryId,
            hasError = events.errorMessage.value.isNotEmpty(),
        )
        when (action) {
            PlayAction.LoadAndPlay -> loadEntry(entry)
            PlayAction.StartLoadedEntry -> startLoadedEntry(entry)
            PlayAction.ResumePlayer -> player.play()
        }
    }

    private fun startLoadedEntry(entry: QueueEntry) {
        pausedEntryId = null
        reporter.start(entry, core.queueState.value.context)
        player.play()
    }

    /** A user skip: the queue moves on, or playback stops at the end of the queue. */
    fun skipToNext() {
        scope.launch {
            try {
                val step = core.queueNext()
                if (!step.moved) {
                    stopAtEnd()
                }
            } catch (error: Exception) {
                fail(describe(error))
            }
        }
    }

    /** Restarts the track past 3 s, otherwise goes back one entry (restarting when there is none). */
    fun skipToPrevious() {
        if (player.currentPosition > RESTART_THRESHOLD_MS) {
            player.seekTo(0)
            return
        }
        scope.launch { goToPreviousEntry() }
    }

    private suspend fun goToPreviousEntry() {
        val entryIdBefore = core.queueState.value.currentEntry?.id
        try {
            val state = core.queuePrevious()
            if (state.currentEntry?.id == entryIdBefore) {
                player.seekTo(0)
            }
        } catch (error: Exception) {
            fail(describe(error))
        }
    }

    private fun applyState(state: QueueState) {
        if (partySuspended) {
            return
        }
        val entry = state.currentEntry
        if (!hasInitialState) {
            // A queue that survived an Activity restart is shown, not started.
            hasInitialState = true
            if (entry != null) {
                return
            }
        }
        if (entry == null) {
            unload()
            return
        }
        if (entry.id == advancingFromEntryId) {
            return
        }
        if (entry.id != loadedEntryId && restOnNextEntry) {
            restOnNextEntry = false
            loadEntryPaused(entry)
            return
        }
        if (entry.id != loadedEntryId) {
            loadEntry(entry)
            return
        }
        syncPreparedEntry(state)
    }

    private fun loadEntry(entry: QueueEntry) {
        loadIntoPlayer(entry, startPlaying = true)
    }

    /** Loads the entry and leaves it paused; no play is recorded until the user presses play. */
    private fun loadEntryPaused(entry: QueueEntry) {
        loadIntoPlayer(entry, startPlaying = false)
    }

    private fun loadIntoPlayer(entry: QueueEntry, startPlaying: Boolean) {
        if (startPlaying) {
            reportProgress(completed = false)
        } else {
            reporter.discard()
        }
        loadedEntryId = entry.id
        pausedEntryId = null
        playerEntryId = null
        preparedEntryId = null
        events.clearError()
        if (startPlaying) {
            reporter.start(entry, core.queueState.value.context)
        } else {
            pausedEntryId = entry.id
        }
        loadJob?.cancel()
        loadJob = scope.launch {
            val resumeMs = lookUpResumeMs(entry)
            // The loudness gain is known before the song is set, so it never starts at the wrong level.
            gains.get(entry.track.videoId)
            if (!startPlaying) {
                player.pause()
            }
            player.setMediaItem(buildMediaItem(entry), resumeMs)
            player.prepare()
            // Play pressed while the load was running clears pausedEntryId (see startLoadedEntry).
            val stillPaused = !startPlaying && pausedEntryId == entry.id
            if (!stillPaused) {
                player.play()
            }
            playerEntryId = entry.id
            syncPreparedEntry(core.queueState.value)
        }
    }

    /**
     * Keeps the media item behind the current one in step with the queue: the next entry when it
     * continues the album, otherwise nothing (and nothing while data saver is on). With the next song
     * already queued, ExoPlayer buffers it ahead and switches without a gap, which loading it after
     * the song ended cannot.
     */
    private fun syncPreparedEntry(state: QueueState) {
        val current = state.currentEntry
        if (partySuspended || current == null || current.id != playerEntryId) {
            return
        }
        var wanted: QueueEntry? = null
        if (!sleepTimer.isWaitingForSongEnd()) {
            wanted = GaplessPlanner.entryToPrepare(state, dataSaver.value)
        }
        if (wanted?.id == preparedEntryId) {
            return
        }
        if (player.mediaItemCount > 1) {
            player.removeMediaItems(1, player.mediaItemCount)
        }
        preparedEntryId = null
        if (wanted != null) {
            val wantedVideoId = wanted.track.videoId
            scope.launch { gains.get(wantedVideoId) }
            player.addMediaItem(buildMediaItem(wanted))
            preparedEntryId = wanted.id
        }
    }

    /**
     * The player moved on into the prepared song by itself. Closes the ended play, advances the
     * queue to match (the entry is already playing, so it is not loaded again) and starts the next play.
     */
    private fun handleGaplessTransition() {
        val enteredEntryId = preparedEntryId
        val endedEntry = core.queueState.value.currentEntry
        if (enteredEntryId == null || endedEntry == null) {
            return
        }
        preparedEntryId = null
        loadedEntryId = enteredEntryId
        playerEntryId = enteredEntryId
        advancingFromEntryId = endedEntry.id
        if (player.currentMediaItemIndex > 0) {
            player.removeMediaItems(0, player.currentMediaItemIndex)
        }
        reporter.report(endedEntry.track.durationSeconds, completed = true)
        scope.launch { advanceQueueIntoPreparedEntry(enteredEntryId) }
    }

    private suspend fun advanceQueueIntoPreparedEntry(enteredEntryId: Long) {
        try {
            val step = core.queueAdvance()
            advancingFromEntryId = null
            followGaplessStep(step, enteredEntryId)
        } catch (error: Exception) {
            advancingFromEntryId = null
            fail(describe(error))
        }
    }

    private fun followGaplessStep(step: QueueStep, enteredEntryId: Long) {
        val entry = step.state.currentEntry
        if (entry == null) {
            unload()
            return
        }
        if (!step.moved || entry.id != enteredEntryId) {
            // The queue went somewhere else in the meantime; follow it.
            loadEntry(entry)
            return
        }
        reporter.start(entry, step.state.context)
        syncPreparedEntry(step.state)
    }

    private suspend fun lookUpResumeMs(entry: QueueEntry): Long {
        val restoredMs = restoredPosition.take(entry.id)
        if (restoredMs > 0) {
            return restoredMs
        }
        if (entry.kind != ItemKind.Episode) {
            return 0
        }
        try {
            val position = core.resumePosition(entry.track.videoId)
            if (position.found) {
                return position.seconds * 1000L
            }
        } catch (error: Exception) {
            // Resuming is a convenience; start from the beginning instead.
        }
        return 0
    }

    private fun buildMediaItem(entry: QueueEntry): MediaItem = buildQueueMediaItem(entry, core.streamUrl(entry.track.videoId))

    private fun unload() {
        reportProgress(completed = false)
        loadJob?.cancel()
        loadedEntryId = null
        pausedEntryId = null
        playerEntryId = null
        preparedEntryId = null
        events.clearError()
        player.stop()
        player.clearMediaItems()
    }

    private fun stopAtEnd() {
        player.pause()
        player.seekTo(0)
    }

    private suspend fun trackEnded() {
        reportProgress(completed = true)
        if (sleepTimer.consumeSongEnd()) {
            advanceAndRest()
            return
        }
        val endedEntryId = core.queueState.value.currentEntry?.id
        try {
            val step = core.queueAdvance()
            if (!step.moved) {
                stopAtEnd()
                return
            }
            if (step.state.currentEntry?.id == endedEntryId) {
                restartCurrent(step.state)
            }
        } catch (error: Exception) {
            fail(describe(error))
        }
    }

    /**
     * End-of-song sleep timer: the queue moves to the next entry, which is shown but not started.
     * Where it cannot move (end of queue, repeat one) the ended song stays, paused at its start.
     */
    private suspend fun advanceAndRest() {
        val endedEntryId = core.queueState.value.currentEntry?.id
        restOnNextEntry = true
        try {
            val step = core.queueAdvance()
            val newEntryId = step.state.currentEntry?.id
            if (!SleepTimerPlanner.restsOnNextEntry(endedEntryId, step.moved, newEntryId)) {
                restOnNextEntry = false
                stopAtEnd()
            }
        } catch (error: Exception) {
            restOnNextEntry = false
            fail(describe(error))
        }
    }

    /**
     * The crossfade moves on before the song ends: closes its play as completed and advances the
     * queue, whose new current entry is then loaded like any other. Returns the new entry id, or
     * null when the queue did not move to a different entry.
     */
    suspend fun advanceForCrossfade(): Long? {
        val endingEntryId = core.queueState.value.currentEntry?.id
        reportProgress(completed = true)
        try {
            val step = core.queueAdvance()
            val newEntryId = step.state.currentEntry?.id
            if (!step.moved || newEntryId == endingEntryId) {
                return null
            }
            return newEntryId
        } catch (error: Exception) {
            fail(describe(error))
            return null
        }
    }

    // Repeat one: the same entry plays again, as a new play.
    private fun restartCurrent(state: QueueState) {
        val entry = state.currentEntry
        if (entry == null) {
            return
        }
        reporter.start(entry, state.context)
        player.seekTo(0)
        player.play()
    }

    // The core's proxy notes a refusal before it answers the player, so by now it knows whether the song is region locked.
    private suspend fun respondToPlayerError(error: PlaybackException, failedItem: MediaItem?) {
        val message = error.message ?: "Playback failed"
        val videoId = failedItem?.mediaId
        if (videoId.isNullOrEmpty() || !askIfUnavailable(videoId)) {
            fail(message)
            return
        }
        if (player.currentMediaItem?.mediaId != videoId) {
            return
        }
        when (PlaybackFailurePlanner.respond(isUnavailable = true, skippedInARow = unavailableSkipsInARow)) {
            FailureResponse.SkipUnavailable -> skipUnavailable(failedItem)
            else -> fail(PlaybackFailurePlanner.UNAVAILABLE_ERROR_MESSAGE)
        }
    }

    private suspend fun askIfUnavailable(videoId: String): Boolean {
        try {
            return core.isTrackUnavailable(videoId)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            return false
        }
    }

    private fun skipUnavailable(failedItem: MediaItem) {
        fail(PlaybackFailurePlanner.UNAVAILABLE_ERROR_MESSAGE)
        unavailableSkipsInARow += 1
        val title = failedItem.mediaMetadata.title?.toString().orEmpty()
        events.notify(PlaybackFailurePlanner.skippedNotice(title))
        skipToNext()
    }

    private fun fail(message: String) {
        reportProgress(completed = false)
        events.reportError(message)
        player.pause()
    }

    private fun reportProgress(completed: Boolean) {
        val progressSeconds = (player.currentPosition / 1000).toInt()
        reporter.report(progressSeconds, completed)
    }

    private suspend fun reportWhilePlaying() {
        while (true) {
            delay(PROGRESS_REPORT_INTERVAL_MS)
            if (player.isPlaying && !partySuspended) {
                reportProgress(completed = false)
                rememberPosition()
            }
        }
    }

    private fun describe(error: Exception): String = error.message ?: error.javaClass.simpleName
}
