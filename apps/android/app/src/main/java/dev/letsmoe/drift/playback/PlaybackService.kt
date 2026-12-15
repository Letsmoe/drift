package dev.letsmoe.drift.playback

import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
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
import dev.letsmoe.drift.sound.NormalizationFollower
import dev.letsmoe.drift.sound.SoundProcessor
import dev.letsmoe.drift.sound.SoundRenderersFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Background playback: owns the ExoPlayer, the media session and the media notification. */
@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var exoPlayer: ExoPlayer
    private lateinit var driver: QueuePlaybackDriver
    private lateinit var party: PartyPlayback
    private lateinit var crossfader: Crossfader
    private lateinit var sleepTimerRunner: SleepTimerRunner
    private lateinit var container: AppContainer
    private lateinit var normalization: NormalizationFollower
    private var mediaSession: MediaLibrarySession? = null

    override fun onCreate() {
        super.onCreate()
        container = (application as DriftApplication).container
        exoPlayer = buildExoPlayer()
        startSoundSettings()
        val sleepTimer = container.sleepTimer
        driver = QueuePlaybackDriver(exoPlayer, container.core, container.playbackEvents, serviceScope, sleepTimer, container.trackGains, container.settings.dataSaver)
        party = PartyPlayback(exoPlayer, container.core, driver, container.settings, OutputProbe(this), container.trackGains, serviceScope)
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
        val callback = AutoLibraryCallback(
            core = container.core,
            libraryBrowser = LibraryBrowser(container.core, tree),
            tree = tree,
            actions = actions,
            scope = serviceScope,
            awaitRestoredQueue = driver::awaitRestoredQueue,
        )
        val session = MediaLibrarySession.Builder(this, QueuePlayer(exoPlayer, driver, crossfader, party), callback).build()
        actions.start(session)
        return session
    }

    private fun buildExoPlayer(): ExoPlayer {
        val processor = SoundProcessor(container.sharedEqualizer)
        val player = ExoPlayer.Builder(this, SoundRenderersFactory(this, processor))
            .setLoadControl(DataSaverLoadControl(container.settings.dataSaver::value))
            .setAudioAttributes(musicAudioAttributes(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        normalization = newNormalization(player, processor)
        normalization.start()
        return player
    }

    // The ending song during a crossfade; the main player keeps the audio focus and the session.
    // It hears the same equaliser and, given the ending song's media item, takes its gain too.
    private fun buildOutgoingPlayer(): ExoPlayer {
        val processor = SoundProcessor(container.sharedEqualizer)
        val player = ExoPlayer.Builder(this, SoundRenderersFactory(this, processor))
            .setLoadControl(DataSaverLoadControl(container.settings.dataSaver::value))
            .setAudioAttributes(musicAudioAttributes(), false)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        newNormalization(player, processor).start()
        return player
    }

    private fun newNormalization(player: ExoPlayer, processor: SoundProcessor): NormalizationFollower {
        return NormalizationFollower(
            player = player,
            processor = processor,
            gains = container.trackGains,
            isEnabled = container.settings.normalizeVolume,
            scope = serviceScope,
        )
    }

    // The equaliser's curve and the volume switch reach the players that are already playing.
    private fun startSoundSettings() {
        serviceScope.launch {
            container.settings.equalizer.collect { settings ->
                container.sharedEqualizer.update(settings.effectiveGains)
            }
        }
        serviceScope.launch {
            container.settings.normalizeVolume.collect { normalization.refresh() }
        }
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
        normalization.release()
        party.release()
        driver.release()
        mediaSession?.release()
        mediaSession = null
        exoPlayer.release()
        serviceScope.cancel()
        super.onDestroy()
    }
}
