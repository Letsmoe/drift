package dev.letsmoe.drift.ui.screens.importing

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.letsmoe.drift.core.model.YouTubeAccountStatus
import dev.letsmoe.drift.importing.ImportState
import dev.letsmoe.drift.importing.describeAccount
import dev.letsmoe.drift.ui.theme.DriftTheme

private const val ACCOUNT_FADE_MS = 200
private const val HERO_END_ALPHA = 0.55f

/** What the Source step offers for YouTube Music: the sign-in, or the signed-in account with sync and sign-out. */
@Composable
internal fun YouTubeAccountSection(
    state: ImportState,
    onSignIn: () -> Unit,
    onSync: () -> Unit,
    onChoose: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeading("YouTube Music account", badge = "Recommended")
        AnimatedContent(
            targetState = state.account,
            contentKey = { account -> account?.signedIn == true },
            transitionSpec = { fadeIn(tween(ACCOUNT_FADE_MS)) togetherWith fadeOut(tween(ACCOUNT_FADE_MS)) },
            label = "accountSection",
        ) { account ->
            if (account != null && account.signedIn) {
                SignedInAccount(account, onSync, onChoose, onSignOut)
            } else {
                SignedOutAccount(onSignIn)
            }
        }
        if (state.isAccountSource) {
            ErrorText(state.errorMessage)
        }
        if (state.sessionExpired) {
            SpringOutlinedButton(onClick = onSignIn) { Text("Sign in again") }
        }
    }
}

@Composable
private fun SignedOutAccount(onSignIn: () -> Unit) {
    val brand = brandOf(ImportProvider.YouTubeMusic)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Brush.linearGradient(listOf(brand.deep, brand.deep.copy(alpha = HERO_END_ALPHA))))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ProviderTile(provider = ImportProvider.YouTubeMusic, size = 52.dp)
                Text(
                    "Sign in to YouTube Music once and bring over your liked songs, playlists, albums, artists and " +
                        "podcasts. Sync again any time to pick up changes.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                )
            }
            SpringButton(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) { Text("Sign in to YouTube Music") }
        }
        DimText("Coming from Spotify, Apple Music, Deezer or Last.fm? See the services below.")
    }
}

@Composable
private fun SignedInAccount(
    account: YouTubeAccountStatus,
    onSync: () -> Unit,
    onChoose: () -> Unit,
    onSignOut: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(DriftTheme.colors.surfaceRaised)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AccountPhoto(account.account.photoUrl)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Signed in as ${account.account.name}",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    describeAccount(account),
                    style = MaterialTheme.typography.bodySmall,
                    color = DriftTheme.colors.textDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            SpringTextButton(onClick = onSignOut) { Text("Sign out") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            SpringButton(onClick = onSync, modifier = Modifier.weight(1f)) { Text("Sync now") }
            SpringOutlinedButton(onClick = onChoose, modifier = Modifier.weight(1f)) { Text("Choose") }
        }
        DimText("Your session stays on this phone and is only used to read your library. Sign out any time.")
    }
}

@Composable
private fun AccountPhoto(photoUrl: String) {
    val shape = CircleShape
    Box(modifier = Modifier.size(40.dp).clip(shape).background(DriftTheme.colors.surfaceHover)) {
        if (photoUrl.isEmpty()) {
            return@Box
        }
        AsyncImage(
            model = photoUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize(),
        )
    }
}

@Composable
internal fun SectionHeading(text: String, badge: String = "") {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text, style = MaterialTheme.typography.titleSmall)
        if (badge.isNotEmpty()) {
            Text(
                badge,
                style = MaterialTheme.typography.labelSmall,
                color = DriftTheme.colors.textMuted,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(DriftTheme.colors.surfaceRaised)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}
