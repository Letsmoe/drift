package dev.letsmoe.drift.ui.screens.importing

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.importing.ImportState
import dev.letsmoe.drift.importing.platform.YouTubeSignInWebView
import dev.letsmoe.drift.ui.LocalBottomOverlayPadding
import dev.letsmoe.drift.ui.theme.DriftTheme

/** Google's login inside a WebView; the controller signs in by itself once the browser holds a YouTube Music session. */
@Composable
internal fun SignInStep(state: ImportState, onPageChanged: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, bottom = LocalBottomOverlayPadding.current + 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BodyText(
            "Sign in with the Google account that holds your YouTube Music library. " +
                "Drift keeps the session on this phone and only uses it to read your library.",
        )
        SignInStatus(state)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp)),
        ) {
            YouTubeSignInWebView(onPageChanged = onPageChanged, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun SignInStatus(state: ImportState) {
    AnimatedVisibility(
        visible = state.isCheckingSignIn,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Text("Checking your sign-in", style = MaterialTheme.typography.bodyMedium, color = DriftTheme.colors.textMuted)
        }
    }
    AnimatedVisibility(
        visible = state.signInErrorMessage.isNotEmpty(),
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
    ) {
        Text(state.signInErrorMessage, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    }
}
