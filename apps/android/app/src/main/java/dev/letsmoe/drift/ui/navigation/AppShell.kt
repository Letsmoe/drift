package dev.letsmoe.drift.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.navigation.NavHostController
import dev.letsmoe.drift.ui.player.NowPlayingPresentation
import dev.letsmoe.drift.ui.player.NowPlayingScreen
import dev.letsmoe.drift.ui.player.rememberSharedCoverModifier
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

/** From this window width the player sits beside the pages instead of covering them. */
private val WideLayoutMinWidth = 840.dp
private val PlayerPanelWidth = 360.dp
private val PaneGap = 8.dp
private val PaneCornerRadius = 24.dp
// A phone is narrower than this; on a tablet the dock would otherwise stretch across the screen.
private val DockMaxWidth = 520.dp

/**
 * The app frame. On a phone: the NavHost under a floating stack of mini player + tab bar, with the
 * Now Playing screen as an overlay above everything. On a wide window: the same NavHost and dock
 * in a rounded pane, with Now Playing as a panel beside it that the user can hide. Screens draw
 * edge to edge; they handle the status bar themselves (top bars use statusBarsPadding) and pad
 * their scrolling content with [LocalBottomOverlayPadding]. The mini player cover and the Now
 * Playing cover are one shared element, so opening the player makes the cover fly.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AppShell() {
    val navController = rememberNavController()
    val playerController = LocalAppContainer.current.playerController
    val currentTrack by playerController.currentTrack.collectAsStateWithLifecycle()
    var isNowPlayingOpen by rememberSaveable { mutableStateOf(false) }
    var isPlayerPanelHidden by rememberSaveable { mutableStateOf(false) }
    var overlayHeight by remember { mutableStateOf(0.dp) }
    val artColors = rememberNowPlayingArtColors()
    val snackbarHostState = remember { SnackbarHostState() }
    var shareCardRequest by remember { mutableStateOf<ShareCardRequest?>(null) }
    OpenJamForInvites(navController)
    OpenNewReleasesFromNotification(navController)
    ShowPlaybackNotices(snackbarHostState)

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(Canvas)) {
        val isWide = maxWidth >= WideLayoutMinWidth
        val openPlayer = {
            isNowPlayingOpen = true
            isPlayerPanelHidden = false
        }
        CompositionLocalProvider(
            LocalNavController provides navController,
            LocalOpenNowPlaying provides openPlayer,
            LocalOpenShareCard provides { request -> shareCardRequest = request },
            LocalSnackbarHostState provides snackbarHostState,
            LocalBottomOverlayPadding provides overlayHeight,
            LocalArtColors provides artColors,
        ) {
            SharedTransitionLayout {
                val frame = ShellFrame(
                    navController = navController,
                    snackbarHostState = snackbarHostState,
                    sharedTransitionScope = this,
                    onDockHeight = { height -> overlayHeight = height },
                    onOpenPlayer = openPlayer,
                )
                if (isWide) {
                    WideFrame(
                        frame = frame,
                        isPanelShown = currentTrack != null && !isPlayerPanelHidden,
                        onHidePanel = { isPlayerPanelHidden = true },
                    )
                } else {
                    PhoneFrame(
                        frame = frame,
                        isPlayerShown = isNowPlayingOpen && currentTrack != null,
                        onClosePlayer = { isNowPlayingOpen = false },
                    )
                }
                ShareCardHost(request = shareCardRequest, onClose = { shareCardRequest = null })
            }
        }
    }
}

/** What both frames are built from. */
@OptIn(ExperimentalSharedTransitionApi::class)
private class ShellFrame(
    val navController: NavHostController,
    val snackbarHostState: SnackbarHostState,
    val sharedTransitionScope: SharedTransitionScope,
    val onDockHeight: (Dp) -> Unit,
    val onOpenPlayer: () -> Unit,
)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun PhoneFrame(frame: ShellFrame, isPlayerShown: Boolean, onClosePlayer: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize()) {
        AppNavHost(frame.navController)
        Dock(
            frame = frame,
            isMiniPlayerAllowed = !isPlayerShown,
            modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = DockMaxWidth),
        )
        NowPlayingOverlay(
            isOpen = isPlayerShown,
            sharedTransitionScope = frame.sharedTransitionScope,
            onClose = onClosePlayer,
        )
        AppSnackbarHost(
            hostState = frame.snackbarHostState,
            isPlayerShown = isPlayerShown,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

// The pages in a rounded pane, the player panel beside it. Both sit inside the system bars, so
// those insets are consumed here and the screens' own status bar padding comes out as zero. The
// keyboard is left out: it covers both panes like it covers a phone screen, instead of squashing
// the panel into the space above it, and pages that need to clear it still see its inset.
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun WideFrame(frame: ShellFrame, isPanelShown: Boolean, onHidePanel: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
            .padding(PaneGap),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(PaneCornerRadius)),
        ) {
            AppNavHost(frame.navController)
            Dock(
                frame = frame,
                isMiniPlayerAllowed = !isPanelShown,
                modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = DockMaxWidth),
            )
            AppSnackbarHost(
                hostState = frame.snackbarHostState,
                isPlayerShown = false,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
        PlayerPanel(frame = frame, isShown = isPanelShown, onHide = onHidePanel)
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun PlayerPanel(frame: ShellFrame, isShown: Boolean, onHide: () -> Unit) {
    AnimatedVisibility(
        visible = isShown,
        enter = expandHorizontally(expandFrom = Alignment.Start) + fadeIn(),
        exit = shrinkHorizontally(shrinkTowards = Alignment.Start) + fadeOut(),
    ) {
        val sharedCover = rememberSharedCoverModifier(frame.sharedTransitionScope, this)
        NowPlayingScreen(
            onClose = onHide,
            sharedCover = sharedCover,
            presentation = NowPlayingPresentation.Panel,
            modifier = Modifier
                .padding(start = PaneGap)
                .width(PlayerPanelWidth)
                .fillMaxHeight(),
        )
    }
}

// The floating mini player and tab bar. Discover plays its own previews, so the queue's mini
// player would only get in the way there.
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Dock(frame: ShellFrame, isMiniPlayerAllowed: Boolean, modifier: Modifier) {
    val density = LocalDensity.current
    val selectedTab = selectedTabOf(frame.navController)
    BottomDock(
        modifier = modifier.onSizeChanged { size -> frame.onDockHeight(with(density) { size.height.toDp() }) },
    ) {
        MiniPlayer(
            isVisible = isMiniPlayerAllowed && selectedTab != Tab.Discover,
            sharedTransitionScope = frame.sharedTransitionScope,
            onOpen = frame.onOpenPlayer,
        )
        FloatingNavBar(
            selectedTab = selectedTab,
            onSelect = { tab -> frame.navController.switchToTab(tab.route) },
        )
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
