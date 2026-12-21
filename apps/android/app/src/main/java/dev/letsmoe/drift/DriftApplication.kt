package dev.letsmoe.drift

import android.app.Application
import android.content.Context
import android.os.Build
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.request.crossfade
import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.importing.ImportController
import dev.letsmoe.drift.importing.platform.ContentResolverImportFileStore
import dev.letsmoe.drift.importing.platform.ServiceImportKeepAlive
import dev.letsmoe.drift.importing.platform.WebViewYouTubeSession
import dev.letsmoe.drift.discover.PreviewPlayer
import dev.letsmoe.drift.downloads.DownloadLocationState
import dev.letsmoe.drift.downloads.DownloadNetworkPolicy
import dev.letsmoe.drift.downloads.DownloadsState
import dev.letsmoe.drift.downloads.platform.ConnectivityNetworkMonitor
import dev.letsmoe.drift.downloads.platform.MediaStoreDownloadVolume
import dev.letsmoe.drift.jam.JamController
import dev.letsmoe.drift.jam.JamKeepAliveWatcher
import dev.letsmoe.drift.jam.platform.NsdJamNetwork
import dev.letsmoe.drift.jam.platform.ServiceJamKeepAlive
import dev.letsmoe.drift.jam.platform.SharedPreferencesJamProfile
import dev.letsmoe.drift.notifications.NotificationPermission
import dev.letsmoe.drift.library.ImpressionLogger
import dev.letsmoe.drift.library.LibraryState
import dev.letsmoe.drift.lyrics.LyricsPrefetcher
import dev.letsmoe.drift.lyrics.LyricsRepository
import dev.letsmoe.drift.player.PlayerController
import dev.letsmoe.drift.playback.PlaybackEvents
import dev.letsmoe.drift.playback.SleepTimer
import dev.letsmoe.drift.recommendations.FeedbackState
import dev.letsmoe.drift.recommendations.HiddenState
import dev.letsmoe.drift.unavailable.UnavailableState
import dev.letsmoe.drift.recommendations.SteeringState
import dev.letsmoe.drift.releases.ReleasesState
import dev.letsmoe.drift.releases.platform.NewReleasesSchedule
import dev.letsmoe.drift.settings.SettingsStore
import dev.letsmoe.drift.settings.SharedPreferencesStorage
import dev.letsmoe.drift.settings.StoredSettings
import dev.letsmoe.drift.sound.SharedEqualizer
import dev.letsmoe.drift.sound.TrackGains
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private const val IMAGE_MEMORY_CACHE_PERCENT = 0.25

/** Hand-wired dependencies; created once with the process. */
class AppContainer(context: Context) {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val core = DriftCore(context.filesDir.absolutePath)
    val playbackEvents = PlaybackEvents()
    val sleepTimer = SleepTimer()
    val playerController = PlayerController(context, core, playbackEvents, applicationScope)
    // Discover's previews have their own players, so they never touch the queue or the play history.
    val previewPlayer = PreviewPlayer(context, core::streamUrl, applicationScope, isDataSaver = { settings.dataSaver.value })
    val libraryState = LibraryState(core, applicationScope)
    val feedbackState = FeedbackState(core, applicationScope)
    val hiddenState = HiddenState(core, applicationScope)
    val unavailableState = UnavailableState(core, applicationScope)
    val steeringState = SteeringState(core, applicationScope)
    val impressionLogger = ImpressionLogger(core, applicationScope)
    val lyricsRepository = LyricsRepository(fetch = { track, allowLrclib -> core.trackLyrics(track, allowLrclib) })
    val importController = ImportController(
        core = core,
        fileStore = ContentResolverImportFileStore(context),
        keepAlive = ServiceImportKeepAlive(context),
        browserSession = WebViewYouTubeSession(),
        scope = applicationScope,
        onLibraryChanged = { libraryState.refreshAfterImport() },
    )
    val settings: SettingsStore = StoredSettings(SharedPreferencesStorage(context))
    private val lyricsPrefetcher = LyricsPrefetcher(
        queue = playerController.queue,
        allowLrclib = settings.allowLrclibLyrics,
        dataSaver = settings.dataSaver,
        repository = lyricsRepository,
        scope = applicationScope,
    )
    val trackGains = TrackGains(core)
    val sharedEqualizer = SharedEqualizer()
    val downloadsState = DownloadsState(core, applicationScope)
    val downloadLocationState = DownloadLocationState(core, applicationScope)
    val downloadNetworkPolicy = DownloadNetworkPolicy(
        core = core,
        downloadOnlyOnWifi = settings.downloadOnlyOnWifi,
        networkMonitor = ConnectivityNetworkMonitor(context),
        scope = applicationScope,
    )
    val jamController = JamController(
        core = core,
        network = NsdJamNetwork(context),
        profile = SharedPreferencesJamProfile(context),
        settings = settings,
        scope = applicationScope,
    )

    val notificationPermission = NotificationPermission(context, SharedPreferencesStorage(context))
    val releasesState = ReleasesState(core, applicationScope)
    private val newReleasesSchedule = NewReleasesSchedule(context)
    private val jamKeepAliveWatcher = JamKeepAliveWatcher(
        state = jamController.state,
        keepAlive = ServiceJamKeepAlive(context),
        scope = applicationScope,
    )

    init {
        offerSharedMusicFolder(context)
        jamKeepAliveWatcher.start()
        lyricsPrefetcher.start()
        keepDownloadLyricsInLineWithSetting()
        keepCoreInLineWithDataSaver()
        scheduleNewReleaseChecks()
        jamController.reportPlaybackOf(
            currentEntry = playerController.currentEntry,
            isPlaying = playerController.isPlaying,
            positionMs = playerController.positionMs,
        )
    }

    // MediaStore lets an app write to a folder under Music with no storage permission from Android 10.
    // Before that the setting is not offered and downloads stay private.
    private fun offerSharedMusicFolder(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return
        }
        core.useDownloadVolume(MediaStoreDownloadVolume(context.contentResolver))
    }

    // Downloads read lyrics too, and ask LRCLIB only while the setting allows it.
    private fun keepDownloadLyricsInLineWithSetting() {
        applicationScope.launch {
            settings.allowLrclibLyrics.collect { isAllowed ->
                try {
                    core.setAllowLrclibForDownloads(isAllowed)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    // The core without downloads has nothing to tell.
                }
            }
        }
    }

    // The core owns no setting: it hears the saved value at startup (a collect starts with it) and every change.
    private fun keepCoreInLineWithDataSaver() {
        applicationScope.launch {
            settings.dataSaver.collect { isOn -> core.setDataSaver(isOn) }
        }
    }

    // The background check runs only while the setting is on; turning it off cancels the schedule.
    private fun scheduleNewReleaseChecks() {
        applicationScope.launch {
            settings.newReleaseNotifications.collect { isEnabled ->
                if (isEnabled) {
                    newReleasesSchedule.start()
                } else {
                    newReleasesSchedule.stop()
                }
            }
        }
    }
}

class DriftApplication : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    // Covers are small and reused across screens: keep a generous memory cache and fade them in.
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .crossfade(150)
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, IMAGE_MEMORY_CACHE_PERCENT).build() }
            .build()

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.playerController.connect()
        container.libraryState.load()
        container.steeringState.load()
        container.hiddenState.load()
        container.unavailableState.start()
        container.downloadNetworkPolicy.start()
        container.downloadsState.start()
        container.releasesState.start()
    }
}
