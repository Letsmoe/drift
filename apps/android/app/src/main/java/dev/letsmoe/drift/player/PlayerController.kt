package dev.letsmoe.drift.player

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.QueueEntry
import dev.letsmoe.drift.core.model.QueueState
import dev.letsmoe.drift.core.model.RepeatMode
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.era.EraSeedKind
import dev.letsmoe.drift.jam.PlayerView
import dev.letsmoe.drift.jam.QueueView
import dev.letsmoe.drift.jam.playerViewOf
import dev.letsmoe.drift.jam.queueViewOf
import dev.letsmoe.drift.playback.PlaybackEvents
import dev.letsmoe.drift.playback.PlaybackService
import dev.letsmoe.drift.vibe.vibeContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch

private const val POSITION_TICK_MS = 250L

/** The queue context of an artist's whole song list, started from the artist page. */
fun artistSongsContext(artistId: String): String = "artist-songs:$artistId"

/**
 * What the UI uses to play music. Queue commands go straight to the Go core; the playback service
 * sees the queue change and loads the new current entry into the player (see
 * QueuePlaybackDriver), so there is a single path from "queue changed" to "player changed".
 * Transport commands (play, pause, seek, next, previous) go through the MediaController so the
 * notification, headset buttons and the app all behave the same.
 */
class PlayerController(
    private val appContext: Context,
    private val core: DriftCore,
    private val playbackEvents: PlaybackEvents,
    private val scope: CoroutineScope,
) {
    private var mediaController: MediaController? = null

    val queue: StateFlow<QueueState> = core.queueState

    // The song the player holds, by video ID: tells a party speaker guest which of the host's entries plays.
    private val mutablePlayerVideoId = MutableStateFlow<String?>(null)

    // The queue's own current entry, except for a party speaker guest, whose player plays the host's song.
    private val playerView: StateFlow<PlayerView> =
        combine(queue, core.jamState, mutablePlayerVideoId) { queueState, jamState, playerVideoId ->
            playerViewOf(queueState, jamState, playerVideoId)
        }.stateIn(scope, SharingStarted.Eagerly, PlayerView(null, ""))

    /** The queue the queue sheet shows: the phone's own, or the host's (read-only) for a party speaker guest. */
    val queueView: StateFlow<QueueView> =
        combine(queue, core.jamState) { queueState, jamState ->
            queueViewOf(queueState, jamState)
        }.stateIn(scope, SharingStarted.Eagerly, QueueView(QueueState.Empty, isHostQueue = false))

    val currentEntry: StateFlow<QueueEntry?> =
        playerView.map { view -> view.entry }.stateIn(scope, SharingStarted.Eagerly, null)

    /** Where the current song was started from: the queue's context, or the host's in a party speaker guest. */
    val playContext: StateFlow<String> =
        playerView.map { view -> view.context }.stateIn(scope, SharingStarted.Eagerly, "")

    val currentTrack: StateFlow<Track?> =
        currentEntry.map { entry -> entry?.track }.stateIn(scope, SharingStarted.Eagerly, null)

    private val mutableIsPlaying = MutableStateFlow(false)

    /** True when playback is running or about to run (buffering included). */
    val isPlaying: StateFlow<Boolean> = mutableIsPlaying.asStateFlow()

    private val mutableIsBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = mutableIsBuffering.asStateFlow()

    private val mutablePositionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = mutablePositionMs.asStateFlow()

    private val mutableDurationMs = MutableStateFlow(0L)

    /** Falls back to the track's catalog duration until the stream reports its own. */
    val durationMs: StateFlow<Long> = mutableDurationMs.asStateFlow()

    val errorMessage: StateFlow<String> = playbackEvents.errorMessage

    private val mutablePlayRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Emits when the user starts playback; the Activity asks for the notification permission. */
    val playRequests: SharedFlow<Unit> = mutablePlayRequests.asSharedFlow()

    private val controllerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            syncFromController(player)
        }
    }

    fun connect() {
        scope.launch {
            val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
            val controller = MediaController.Builder(appContext, token).buildAsync().await()
            controller.addListener(controllerListener)
            mediaController = controller
            syncFromController(controller)
            runPositionTicker()
        }
        scope.launch {
            currentEntry.collect { syncDurationFallback() }
        }
    }

    private suspend fun runPositionTicker() {
        while (true) {
            delay(POSITION_TICK_MS)
            val controller = mediaController
            if (controller != null && mutableIsPlaying.value) {
                mutablePositionMs.value = controller.currentPosition
            }
        }
    }

    private fun syncFromController(player: Player) {
        val wantsToPlay = player.playWhenReady
        val state = player.playbackState
        mutableIsPlaying.value = wantsToPlay && (state == Player.STATE_READY || state == Player.STATE_BUFFERING)
        mutableIsBuffering.value = wantsToPlay && state == Player.STATE_BUFFERING
        mutablePositionMs.value = player.currentPosition
        mutablePlayerVideoId.value = player.currentMediaItem?.mediaId
        if (player.duration != C.TIME_UNSET) {
            mutableDurationMs.value = player.duration
            return
        }
        syncDurationFallback()
    }

    private fun syncDurationFallback() {
        val track = currentTrack.value
        if (track == null) {
            mutableDurationMs.value = 0
            return
        }
        val controllerDuration = mediaController?.duration ?: C.TIME_UNSET
        if (controllerDuration == C.TIME_UNSET) {
            mutableDurationMs.value = track.durationSeconds * 1000L
        }
    }

    // Queue commands

    fun playTracks(tracks: List<Track>, kind: ItemKind = ItemKind.Song, startIndex: Int = 0, context: String = "track") {
        mutablePlayRequests.tryEmit(Unit)
        runQueueCommand { core.queuePlay(tracks, kind, startIndex, context) }
    }

    /**
     * Plays the core's current rabbit hole from [fromStep], starting at that step's song number
     * [trackIndex]; autoplay then extends the chain instead of the radio.
     */
    fun playHole(fromStep: Int, trackIndex: Int = 0) {
        mutablePlayRequests.tryEmit(Unit)
        runQueueCommand { core.holePlay(fromStep, trackIndex) }
    }

    /**
     * Replaces the queue with an era radio of [decade] and starts it; autoplay then keeps to the
     * decade. Returns false, after reporting why, when no song of the decade was found.
     */
    suspend fun startEraRadio(seedKind: EraSeedKind, seedId: String, seedName: String, decade: Int): Boolean {
        mutablePlayRequests.tryEmit(Unit)
        try {
            core.eraStart(seedKind, seedId, seedName, decade)
            return true
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            playbackEvents.reportError(error.message ?: error.javaClass.simpleName)
            return false
        }
    }

    /**
     * Plays every song of the artist [artistId] with context `artist-songs:<id>`, or shuffled when
     * [shuffle] is set. Playing again while that queue is current pauses or resumes it instead.
     * Reads the songs first, which takes a moment; a failure or an artist without songs is reported.
     */
    suspend fun playArtistSongs(artistId: String, shuffle: Boolean) {
        val context = artistSongsContext(artistId)
        if (!shuffle && isContextCurrent(context)) {
            toggle()
            return
        }
        try {
            val tracks = core.artistSongs(artistId)
            if (tracks.isEmpty()) {
                playbackEvents.reportError("No songs found for this artist")
                return
            }
            if (shuffle) {
                shuffleContext(tracks, context)
                return
            }
            playContext(tracks, context)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            playbackEvents.reportError(error.message ?: error.javaClass.simpleName)
        }
    }

    /**
     * Plays a vibe mix from [startIndex]; autoplay then keeps adding songs for [phrase]. The mix
     * that is already playing is paused or resumed instead when [track] is its current song.
     */
    fun playVibe(phrase: String, tracks: List<Track>, startIndex: Int = 0, track: Track? = null) {
        if (tracks.isEmpty()) {
            return
        }
        if (track != null && isCurrent(track) && isContextCurrent(vibeContext(phrase))) {
            toggle()
            return
        }
        mutablePlayRequests.tryEmit(Unit)
        runQueueCommand { core.vibePlay(phrase, tracks, startIndex) }
    }

    /** Plays a vibe mix from a random song with shuffle on. */
    fun shuffleVibe(phrase: String, tracks: List<Track>) {
        if (tracks.isEmpty()) {
            return
        }
        mutablePlayRequests.tryEmit(Unit)
        runQueueCommand {
            core.queueSetShuffle(true)
            core.vibePlay(phrase, tracks, tracks.indices.random())
        }
    }

    fun playNext(tracks: List<Track>) = runQueueCommand { core.queuePlayNext(tracks) }

    /** Puts [track] back into the queue at [index], e.g. to undo a removal. */
    fun insertIntoQueue(track: Track, index: Int) = runQueueCommand { core.queueInsert(listOf(track), index) }

    fun addToQueue(tracks: List<Track>) = runQueueCommand { core.queueAdd(tracks) }

    fun jump(entryId: Long) = runQueueCommand { core.queueJump(entryId) }

    fun remove(entryId: Long) = runQueueCommand { core.queueRemove(entryId) }

    fun move(entryId: Long, newIndex: Int) = runQueueCommand { core.queueMove(entryId, newIndex) }

    fun clearQueue() = runQueueCommand { core.queueClear() }

    fun setShuffle(enabled: Boolean) = runQueueCommand { core.queueSetShuffle(enabled) }

    fun toggleShuffle() = setShuffle(!queue.value.shuffle)

    /** Cycles repeat off, all, one, off. */
    fun cycleRepeat() {
        val nextMode = when (queue.value.repeat) {
            RepeatMode.Off -> RepeatMode.All
            RepeatMode.All -> RepeatMode.One
            RepeatMode.One -> RepeatMode.Off
        }
        runQueueCommand { core.queueSetRepeat(nextMode) }
    }

    fun setAutoplay(enabled: Boolean) = runQueueCommand { core.queueSetAutoplay(enabled) }

    /** Plays the track when it is not current, otherwise pauses or resumes it. */
    fun playOrToggle(
        track: Track,
        tracks: List<Track> = listOf(track),
        startIndex: Int = 0,
        context: String = "track",
        kind: ItemKind = ItemKind.Song,
    ) {
        if (isCurrent(track)) {
            toggle()
            return
        }
        playTracks(tracks, kind, startIndex, context)
    }

    /** True when the queue was started from [context] (`album:<id>`, `liked`, ...) and has a current track. */
    fun isContextCurrent(context: String): Boolean = queue.value.context == context && currentTrack.value != null

    /** Starts the context from the top (or a random track with shuffle on), or toggles it when it is current. */
    fun playContext(tracks: List<Track>, context: String, kind: ItemKind = ItemKind.Song) {
        if (tracks.isEmpty()) {
            return
        }
        if (isContextCurrent(context)) {
            toggle()
            return
        }
        var startIndex = 0
        if (queue.value.shuffle) {
            startIndex = tracks.indices.random()
        }
        playTracks(tracks, kind, startIndex, context)
    }

    /** Turns shuffle on and starts the context at a random track. */
    fun shuffleContext(tracks: List<Track>, context: String, kind: ItemKind = ItemKind.Song) {
        if (tracks.isEmpty()) {
            return
        }
        mutablePlayRequests.tryEmit(Unit)
        runQueueCommand {
            core.queueSetShuffle(true)
            core.queuePlay(tracks, kind, tracks.indices.random(), context)
        }
    }

    fun isCurrent(track: Track): Boolean = currentTrack.value?.videoId == track.videoId

    private fun runQueueCommand(command: suspend () -> Unit) {
        scope.launch {
            try {
                command()
            } catch (error: Exception) {
                playbackEvents.reportError(error.message ?: error.javaClass.simpleName)
            }
        }
    }

    // Transport commands

    fun toggle() {
        val controller = mediaController
        if (controller == null || currentTrack.value == null) {
            return
        }
        if (mutableIsPlaying.value) {
            controller.pause()
            return
        }
        mutablePlayRequests.tryEmit(Unit)
        controller.play()
    }

    /** Pauses what is playing for something else that needs the speakers; true when something was playing. */
    fun pauseIfPlaying(): Boolean {
        val controller = mediaController
        if (controller == null || !mutableIsPlaying.value) {
            return false
        }
        controller.pause()
        return true
    }

    /** Continues the paused song of the queue without asking for the notification permission again. */
    fun resumePaused() {
        val controller = mediaController
        if (controller == null || currentTrack.value == null) {
            return
        }
        controller.play()
    }

    /**
     * Plays [track] right away and keeps the rest of the queue: it goes in behind the current song
     * and the queue moves on to it. An empty queue just starts with it.
     */
    fun playNow(track: Track, context: String) {
        mutablePlayRequests.tryEmit(Unit)
        if (queue.value.entries.isEmpty()) {
            runQueueCommand { core.queuePlay(listOf(track), ItemKind.Song, 0, context) }
            return
        }
        runQueueCommand {
            core.queuePlayNext(listOf(track))
            core.queueNext()
        }
    }

    fun next() {
        mediaController?.seekToNext()
    }

    fun previous() {
        mediaController?.seekToPrevious()
    }

    fun seekTo(positionMs: Long) {
        mutablePositionMs.value = positionMs
        mediaController?.seekTo(positionMs)
    }
}
