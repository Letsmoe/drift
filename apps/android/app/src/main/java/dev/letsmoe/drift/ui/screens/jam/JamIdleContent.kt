package dev.letsmoe.drift.ui.screens.jam

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.JamNearby
import dev.letsmoe.drift.ui.LocalBottomOverlayPadding
import dev.letsmoe.drift.ui.components.JamAvatar
import dev.letsmoe.drift.ui.components.popIn
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.screens.importing.SpringButton
import dev.letsmoe.drift.ui.screens.importing.SpringOutlinedButton
import dev.letsmoe.drift.ui.theme.DriftTheme

/** What the user can do outside a jam: host one, join one nearby, or enter a code. */
internal class JamIdleActions(
    val onHost: () -> Unit,
    val onJoinNearby: (String) -> Unit,
    val onJoinCode: (String) -> Unit,
    val onNameChange: (String) -> Unit,
)

@Composable
internal fun JamIdleContent(name: String, nearby: List<JamNearby>, actions: JamIdleActions) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = LocalBottomOverlayPadding.current + 16.dp),
    ) {
        item(key = "intro") {
            Text(
                text = "Share one queue with the people in the room. Everyone can add songs, even without internet, and one phone plays.",
                style = MaterialTheme.typography.bodyMedium,
                color = DriftTheme.colors.textDim,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        item(key = "name") { NameField(name = name, onNameChange = actions.onNameChange) }
        item(key = "host") {
            SpringButton(onClick = actions.onHost, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("Host a jam")
            }
        }
        nearbySection(nearby, actions.onJoinNearby)
        item(key = "code") { JoinCodeField(onJoin = actions.onJoinCode) }
    }
}

@Composable
private fun NameField(name: String, onNameChange: (String) -> Unit) {
    var draft by remember(name) { mutableStateOf(name) }
    OutlinedTextField(
        value = draft,
        onValueChange = { text ->
            draft = text
            onNameChange(text)
        },
        label = { Text("Your name in jams") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

private fun LazyListScope.nearbySection(nearby: List<JamNearby>, onJoin: (String) -> Unit) {
    item(key = "nearby-title") { JamSectionTitle("Nearby jams") }
    if (nearby.isEmpty()) {
        item(key = "nearby-empty") { SearchingForJams() }
    }
    items(nearby, key = { found -> found.id }) { found ->
        NearbyRow(found = found, onClick = { onJoin(found.id) }, modifier = Modifier.arriving(this))
    }
}

@Composable
private fun NearbyRow(found: JamNearby, onClick: () -> Unit, modifier: Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .pressScaleClickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        JamAvatar(name = found.name, size = 48.dp, modifier = Modifier.popIn())
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${found.name}'s jam",
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text("Ask to join", style = MaterialTheme.typography.bodySmall, color = DriftTheme.colors.textDim)
        }
    }
}

@Composable
private fun SearchingForJams() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        Text(
            text = "Looking for jams on this network",
            style = MaterialTheme.typography.bodyMedium,
            color = DriftTheme.colors.textDim,
        )
    }
}

@Composable
private fun JoinCodeField(onJoin: (String) -> Unit) {
    var code by remember { mutableStateOf("") }
    JamSectionTitle("Join with a code")
    OutlinedTextField(
        value = code,
        onValueChange = { text -> code = text },
        label = { Text("Code from the host") },
        placeholder = { Text("XXXX-XXXX-XXXX-XXXX") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { onJoin(code) }),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    )
    SpringOutlinedButton(
        onClick = { onJoin(code) },
        enabled = code.isNotBlank(),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text("Join")
    }
    Text(
        text = "Or scan the host's QR code with your camera app. It opens Drift and joins.",
        style = MaterialTheme.typography.bodySmall,
        color = DriftTheme.colors.textDim,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}
