package dev.letsmoe.drift.playback

import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import dev.letsmoe.drift.AppContainer
import dev.letsmoe.drift.DriftApplication
import dev.letsmoe.drift.auto.AutoLibraryCallback
import dev.letsmoe.drift.auto.AutoPlayerActions
import dev.letsmoe.drift.auto.BrowseTree
import dev.letsmoe.drift.auto.LibraryBrowser
import dev.letsmoe.drift.playback.party.OutputProbe
import dev.letsmoe.drift.playback.party.PartyPlayback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** Background playback: owns the ExoPlayer, the media session and the media notification. */
class PlaybackService : MediaLibraryService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var exoPlayer: ExoPlayer
    private lateinit var driver: QueuePlaybackDriver
    private lateinit var party: PartyPlayback
    private lateinit var crossfader: Crossfader
    private lateinit var sleepTimerRunner: SleepTimerRunner
    private var mediaSession: MediaLibrarySession? = null

    override fun onCreate() {
        super.onCreate()
        val container = (application as DriftApplication).container
        exoPlayer = buildExoPlayer()
        val sleepTimer = container.sleepTimer
        driver = QueuePlaybackDriver(exoPlayer, container.core, container.playbackEvents, serviceScope, sleepTimer)
        party = PartyPlayback(exoPlayer, container.core, driver, container.settings, OutputProbe(this), serviceScope)
        crossfader = Crossfader(
            mainPlayer = exoPlayer,
            createOutgoingPlayer = ::buildOutgoingPlayer,
            settings = container.settings,
            core = container.core,
            scope = serviceScope,
            advanceQueue = { driver.advanceForCrossfade() },
            outputGain = sleepTimer::volumeFactor,
            isCrossfadeAllowed = { !sleepTimer.isWaitingForSongEnd() && !party.isActive },
        )
        sleepTimerRunner = SleepTimerRunner(sleepTimer, exoPlayer, container.core, crossfader, serviceScope)
        driver.start()
        party.start()
        crossfader.start()
        sleepTimerRunner.start()
        mediaSession = buildLibrarySession(container)
    }

    // The session is also the media library Android Auto browses; see AutoLibraryCallback.
    private fun buildLibrarySession(container: AppContainer): MediaLibrarySession {
        val tree = BrowseTree()
        val actions = AutoPlayerActions(container.core, container.libraryState, serviceScope)
        val callback = AutoLibraryCallback(container.core, LibraryBrowser(container.core, tree), tree, actions, serviceScope)
        val session = MediaLibrarySession.Builder(this, QueuePlayer(exoPlayer, driver, crossfader, party), callback).build()
        actions.start(session)
        return session
    }

    private fun buildExoPlayer(): ExoPlayer {
        return ExoPlayer.Builder(this)
            .setAudioAttributes(musicAudioAttributes(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
    }

    // The ending song during a crossfade; the main player keeps the audio focus and the session.
    private fun buildOutgoingPlayer(): ExoPlayer {
        return ExoPlayer.Builder(this)
            .setAudioAttributes(musicAudioAttributes(), false)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
    }

    private fun musicAudioAttributes(): AudioAttributes {
        return AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!exoPlayer.playWhenReady) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        // Nothing runs the timer once the service is gone.
        (application as DriftApplication).container.sleepTimer.cancel()
        crossfader.release()
        party.release()
        driver.release()
        mediaSession?.release()
        mediaSession = null
        exoPlayer.release()
        serviceScope.cancel()
        super.onDestroy()
    }
}
