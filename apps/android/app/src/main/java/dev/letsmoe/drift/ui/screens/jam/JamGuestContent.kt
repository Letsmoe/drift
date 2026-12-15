package dev.letsmoe.drift.ui.screens.jam

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.JamState
import dev.letsmoe.drift.jam.canAddSongs
import dev.letsmoe.drift.jam.connectionLabel
import dev.letsmoe.drift.jam.guestQueueRows
import dev.letsmoe.drift.jam.hasEnded
import dev.letsmoe.drift.ui.LocalBottomOverlayPadding
import dev.letsmoe.drift.ui.components.JamAvatar
import dev.letsmoe.drift.ui.components.popIn
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.screens.importing.SpringButton
import dev.letsmoe.drift.ui.screens.importing.SpringTextButton
import dev.letsmoe.drift.ui.theme.DriftTheme

/** What a guest can do in somebody else's jam. */
internal class JamGuestActions(
    val onAddSongs: () -> Unit,
    val onLeave: () -> Unit,
)

@Composable
internal fun JamGuestContent(
    state: JamState,
    offsetMillis: Int,
    actions: JamGuestActions,
    partyActions: PartyActions,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = LocalBottomOverlayPadding.current + 16.dp),
    ) {
        item(key = "banner") { ConnectionBanner(label = connectionLabel(state)) }
        item(key = "party") {
            PartySection(party = state.party, offsetMillis = offsetMillis, isHost = false, actions = partyActions)
        }
        peopleRow(state)
        item(key = "add") {
            SpringButton(
                onClick = actions.onAddSongs,
                enabled = state.canAddSongs,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Icon(DriftIcons.Add.outline, contentDescription = null)
                Text("Add songs", modifier = Modifier.padding(start = 8.dp))
            }
        }
        queueRowsOf(state)
        item(key = "leave") {
            SpringTextButton(onClick = actions.onLeave, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp)) {
                Text(leaveLabel(state), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

private fun leaveLabel(state: JamState): String {
    if (state.hasEnded) {
        return "Close"
    }
    return "Leave jam"
}

private fun LazyListScope.peopleRow(state: JamState) {
    if (state.members.isEmpty()) {
        return
    }
    item(key = "people") {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(state.members, key = { member -> member.id }) { member ->
                JamAvatar(name = member.name, size = 44.dp, isOnline = member.online, modifier = Modifier.popIn())
            }
        }
    }
}

private fun LazyListScope.queueRowsOf(state: JamState) {
    val rows = guestQueueRows(state)
    item(key = "queue-title") { JamSectionTitle("Queue") }
    if (rows.isEmpty()) {
        item(key = "queue-empty") {
            Text(
                text = "Nothing is queued yet. Add the first song.",
                style = MaterialTheme.typography.bodyMedium,
                color = DriftTheme.colors.textDim,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
    items(rows, key = { row -> row.key }) { row ->
        JamQueueRowView(row = row, modifier = Modifier.arriving(this))
    }
}
