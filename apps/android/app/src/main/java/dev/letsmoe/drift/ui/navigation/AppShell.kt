package dev.letsmoe.drift.ui.navigation

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.components.showMessage
import dev.letsmoe.drift.ui.LocalBottomOverlayPadding
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.LocalOpenNowPlaying
import dev.letsmoe.drift.ui.LocalSnackbarHostState
import dev.letsmoe.drift.ui.player.MiniPlayer
import dev.letsmoe.drift.ui.player.NowPlayingOverlay
import dev.letsmoe.drift.ui.player.rememberNowPlayingArtColors
import dev.letsmoe.drift.ui.share.LocalOpenShareCard
import dev.letsmoe.drift.ui.share.ShareCardHost
import dev.letsmoe.drift.ui.share.ShareCardRequest
import dev.letsmoe.drift.ui.screens.album.AlbumScreen
import dev.letsmoe.drift.ui.screens.artist.ArtistScreen
import dev.letsmoe.drift.ui.screens.discover.DiscoverScreen
import dev.letsmoe.drift.ui.screens.downloads.DownloadsScreen
import dev.letsmoe.drift.ui.screens.era.EraRadioScreen
import dev.letsmoe.drift.ui.screens.vibe.VibeScreen
import dev.letsmoe.drift.ui.screens.history.HistoryScreen
import dev.letsmoe.drift.ui.screens.home.HomeScreen
import dev.letsmoe.drift.ui.screens.importing.ImportScreen
import dev.letsmoe.drift.ui.screens.jam.JamScreen
import dev.letsmoe.drift.ui.screens.library.LibraryScreen
import dev.letsmoe.drift.ui.screens.likedsongs.LikedSongsScreen
import dev.letsmoe.drift.ui.screens.localplaylist.LocalPlaylistScreen
import dev.letsmoe.drift.ui.screens.playlist.PlaylistScreen
import dev.letsmoe.drift.ui.screens.releases.NewReleasesScreen
import dev.letsmoe.drift.ui.screens.podcast.PodcastScreen
import dev.letsmoe.drift.ui.screens.podcasts.PodcastsScreen
import dev.letsmoe.drift.ui.screens.hole.RabbitHoleScreen
import dev.letsmoe.drift.ui.screens.equalizer.EqualizerScreen
import dev.letsmoe.drift.ui.screens.hidden.HiddenScreen
import dev.letsmoe.drift.ui.screens.recap.RecapScreen
import dev.letsmoe.drift.ui.screens.search.SearchScreen
import dev.letsmoe.drift.ui.screens.settings.SettingsScreen
import dev.letsmoe.drift.ui.screens.smartplaylist.SmartPlaylistEditorScreen
import dev.letsmoe.drift.ui.screens.smartplaylist.SmartPlaylistScreen
import dev.letsmoe.drift.ui.theme.Canvas
import dev.letsmoe.drift.ui.theme.LocalArtColors
import dev.letsmoe.drift.ui.theme.artBackdrop

/**
 * The app frame: the NavHost under a floating stack of mini player + tab bar, with the Now
 * Playing screen as an overlay above everything. Screens draw edge to edge; they handle the
 * status bar themselves (top bars use statusBarsPadding) and pad their scrolling content with
 * [LocalBottomOverlayPadding]. The mini player cover and the Now Playing cover are one shared
 * element, so opening the player makes the cover fly up.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AppShell() {
    val navController = rememberNavController()
    val playerController = LocalAppContainer.current.playerController
    val currentTrack by playerController.currentTrack.collectAsStateWithLifecycle()
    var isNowPlayingOpen by rememberSaveable { mutableStateOf(false) }
    var overlayHeight by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    val isPlayerShown = isNowPlayingOpen && currentTrack != null
    val artColors = rememberNowPlayingArtColors()
    val snackbarHostState = remember { SnackbarHostState() }
    val selectedTab = selectedTabOf(navController)
    // Discover plays its own previews, so the queue's mini player would only get in the way there.
    val isMiniPlayerHidden = isPlayerShown || selectedTab == Tab.Discover
    var shareCardRequest by remember { mutableStateOf<ShareCardRequest?>(null) }
    OpenJamForInvites(navController)
    OpenNewReleasesFromNotification(navController)
    ShowPlaybackNotices(snackbarHostState)

    CompositionLocalProvider(
        LocalNavController provides navController,
        LocalOpenNowPlaying provides { isNowPlayingOpen = true },
        LocalOpenShareCard provides { request -> shareCardRequest = request },
        LocalSnackbarHostState provides snackbarHostState,
        LocalBottomOverlayPadding provides overlayHeight,
        LocalArtColors provides artColors,
    ) {
        SharedTransitionLayout {
            Box(modifier = Modifier.fillMaxSize().background(Canvas)) {
                AppNavHost(navController)
                BottomDock(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .onSizeChanged { size -> overlayHeight = with(density) { size.height.toDp() } },
                ) {
                    MiniPlayer(
                        isVisible = !isMiniPlayerHidden,
                        sharedTransitionScope = this@SharedTransitionLayout,
                        onOpen = { isNowPlayingOpen = true },
                    )
                    FloatingNavBar(
                        selectedTab = selectedTab,
                        onSelect = { tab -> navController.switchToTab(tab.route) },
                    )
                }
                NowPlayingOverlay(
                    isOpen = isPlayerShown,
                    sharedTransitionScope = this@SharedTransitionLayout,
                    onClose = { isNowPlayingOpen = false },
                )
                ShareCardHost(request = shareCardRequest, onClose = { shareCardRequest = null })
                AppSnackbarHost(
                    hostState = snackbarHostState,
                    isPlayerShown = isPlayerShown,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}

// A scanned jam QR code opens the app on the Jam page, which takes the code and joins.
@Composable
private fun OpenJamForInvites(navController: androidx.navigation.NavController) {
    val jamController = LocalAppContainer.current.jamController
    val invite by jamController.pendingInvite.collectAsStateWithLifecycle()
    LaunchedEffect(invite) {
        if (invite != null) {
            navController.openJam()
        }
    }
}

// Tapping the new releases notification opens the page with all of them.
@Composable
private fun OpenNewReleasesFromNotification(navController: androidx.navigation.NavController) {
    val releasesState = LocalAppContainer.current.releasesState
    val isRequested by releasesState.openPageRequested.collectAsStateWithLifecycle()
    LaunchedEffect(isRequested) {
        if (isRequested) {
            navController.openNewReleases()
            releasesState.pageOpened()
        }
    }
}

// A song the player skipped on its own, such as one that is region locked, is explained in a snackbar.
@Composable
private fun ShowPlaybackNotices(snackbarHostState: SnackbarHostState) {
    val playbackEvents = LocalAppContainer.current.playbackEvents
    LaunchedEffect(playbackEvents) {
        playbackEvents.notices.collect { message -> snackbarHostState.showMessage(message) }
    }
}

// Sits above the mini player and tab bar, or above the system bar while Now Playing covers them.
@Composable
private fun AppSnackbarHost(hostState: SnackbarHostState, isPlayerShown: Boolean, modifier: Modifier) {
    // The dock height already includes the system navigation bar.
    var placement = modifier.padding(bottom = LocalBottomOverlayPadding.current)
    if (isPlayerShown) {
        placement = modifier.navigationBarsPadding()
    }
    SnackbarHost(hostState = hostState, modifier = placement)
}

// The tab that owns the current destination; detail pages keep the tab they were opened from.
@Composable
private fun selectedTabOf(navController: androidx.navigation.NavController): Tab {
    val backStackEntry by navController.currentBackStackEntryAsState()
    var lastTab by remember { mutableStateOf(Tab.Home) }
    val destination = backStackEntry?.destination
    if (destination != null) {
        val owningTab = tabOwning(destination)
        if (owningTab != null) {
            lastTab = owningTab
        }
    }
    return lastTab
}

private fun tabOwning(destination: androidx.navigation.NavDestination): Tab? {
    val routesByTab = listOf(
        Tab.Home to listOf(Routes.Home::class),
        Tab.Discover to listOf(Routes.Discover::class),
        Tab.Podcasts to listOf(Routes.Podcasts::class),
        Tab.Library to listOf(
            Routes.Library::class,
            Routes.LikedSongs::class,
            Routes.LocalPlaylist::class,
            Routes.SmartPlaylist::class,
            Routes.SmartPlaylistEditor::class,
            Routes.Import::class,
            Routes.Downloads::class,
            Routes.History::class,
            Routes.Recap::class,
            Routes.Settings::class,
            Routes.Hidden::class,
            Routes.Equalizer::class,
            Routes.EraRadio::class,
            Routes.Jam::class,
        ),
    )
    for ((tab, routes) in routesByTab) {
        val owns = destination.hierarchy.any { node -> routes.any { route -> node.hasRoute(route) } }
        if (owns) {
            return tab
        }
    }
    return null
}

@Composable
private fun AppNavHost(navController: androidx.navigation.NavHostController) {
    NavHost(
        navController = navController,
        startDestination = Routes.Home,
        enterTransition = { enterTransitionFor(initialState.destination, targetState.destination) },
        exitTransition = { exitTransitionFor(initialState.destination, targetState.destination) },
        popEnterTransition = { popEnterTransitionFor(initialState.destination, targetState.destination) },
        popExitTransition = { popExitTransitionFor(initialState.destination, targetState.destination) },
        // The back gesture would otherwise use the library's zoom; it follows the same slide as back.
        predictivePopEnterTransition = { popEnterTransitionFor(initialState.destination, targetState.destination) },
        predictivePopExitTransition = { popExitTransitionFor(initialState.destination, targetState.destination) },
    ) {
        screen<Routes.Home> { HomeScreen() }
        screen<Routes.Search> { entry ->
            val route = entry.toRoute<Routes.Search>()
            SearchScreen(podcasts = route.podcasts, addsToJam = route.jam)
        }
        screen<Routes.Discover> { DiscoverScreen() }
        screen<Routes.Jam> { JamScreen() }
        screen<Routes.Podcasts> { PodcastsScreen() }
        screen<Routes.Library> { LibraryScreen() }
        screen<Routes.Album> { entry -> AlbumScreen(albumId = entry.toRoute<Routes.Album>().id) }
        screen<Routes.Playlist> { entry -> PlaylistScreen(playlistId = entry.toRoute<Routes.Playlist>().id) }
        screen<Routes.Artist> { entry -> ArtistScreen(artistId = entry.toRoute<Routes.Artist>().id) }
        screen<Routes.RabbitHole> { entry -> RabbitHoleScreen(artistId = entry.toRoute<Routes.RabbitHole>().artistId) }
        screen<Routes.Podcast> { entry -> PodcastScreen(podcastId = entry.toRoute<Routes.Podcast>().id) }
        screen<Routes.LikedSongs> { LikedSongsScreen() }
        screen<Routes.Import> { ImportScreen() }
        screen<Routes.Downloads> { DownloadsScreen() }
        screen<Routes.History> { HistoryScreen() }
        screen<Routes.Recap> { RecapScreen() }
        screen<Routes.Settings> { SettingsScreen() }
        screen<Routes.Hidden> { HiddenScreen() }
        screen<Routes.Equalizer> { EqualizerScreen() }
        screen<Routes.EraRadio> { EraRadioScreen() }
        screen<Routes.Vibe> { entry -> VibeScreen(phrase = entry.toRoute<Routes.Vibe>().phrase) }
        screen<Routes.NewReleases> { NewReleasesScreen() }
        screen<Routes.LocalPlaylist> { entry ->
            LocalPlaylistScreen(playlistId = entry.toRoute<Routes.LocalPlaylist>().id)
        }
        screen<Routes.SmartPlaylist> { entry ->
            SmartPlaylistScreen(playlistId = entry.toRoute<Routes.SmartPlaylist>().id)
        }
        screen<Routes.SmartPlaylistEditor> { entry ->
            SmartPlaylistEditorScreen(playlistId = entry.toRoute<Routes.SmartPlaylistEditor>().id)
        }
    }
}

// Every destination paints the opaque backdrop so overlapping transitions never show through.
private inline fun <reified Route : Any> NavGraphBuilder.screen(
    crossinline content: @Composable (NavBackStackEntry) -> Unit,
) {
    composable<Route> { entry ->
        Box(modifier = Modifier.fillMaxSize().artBackdrop(LocalArtColors.current)) { content(entry) }
    }
}
