package dev.letsmoe.drift.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import dev.letsmoe.drift.AppContainer

/** The hand-wired dependencies; provided once at the root. Use `LocalAppContainer.current.playerController` etc. */
val LocalAppContainer = compositionLocalOf<AppContainer> { error("AppContainer not provided") }

/** The app's NavController, so shared components can navigate without callbacks threaded through. */
val LocalNavController = compositionLocalOf<NavController> { error("NavController not provided") }

/** The app-wide snackbar, shown above the player and tab bar; outlives sheets and dialogs. */
val LocalSnackbarHostState = staticCompositionLocalOf<SnackbarHostState> { error("SnackbarHostState not provided") }

/** Opens the Now Playing screen over the app, e.g. after a song was started from a page. */
val LocalOpenNowPlaying = staticCompositionLocalOf<() -> Unit> { {} }

/**
 * Height of the floating mini player + tab bar stack (including the system navigation bar).
 * Scrolling screens add it as bottom content padding so content can scroll under the bars.
 */
val LocalBottomOverlayPadding = compositionLocalOf { 0.dp }

