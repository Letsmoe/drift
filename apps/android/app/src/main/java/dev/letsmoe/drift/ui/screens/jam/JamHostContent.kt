package dev.letsmoe.drift.ui.screens.jam

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.letsmoe.drift.core.model.JamMember
import dev.letsmoe.drift.core.model.JamState
import dev.letsmoe.drift.core.model.QueueState
import dev.letsmoe.drift.jam.hostNameOf
import dev.letsmoe.drift.jam.queueRows
import dev.letsmoe.drift.ui.LocalBottomOverlayPadding
import dev.letsmoe.drift.ui.components.JamAvatar
import dev.letsmoe.drift.ui.components.popIn
import dev.letsmoe.drift.ui.screens.importing.SpringButton
import dev.letsmoe.drift.ui.screens.importing.SpringOutlinedButton
import dev.letsmoe.drift.ui.screens.importing.SpringTextButton
import dev.letsmoe.drift.ui.theme.DriftTheme

private const val CODE_LETTER_SPACING = 2

/** What the host can do in their own jam. */
internal class JamHostActions(
    val onApprove: (String) -> Unit,
    val onDecline: (String) -> Unit,
    val onShare: () -> Unit,
    val onEnd: () -> Unit,
)

@Composable
internal fun JamHostContent(
    state: JamState,
    hostQueue: QueueState,
    offsetMillis: Int,
    actions: JamHostActions,
    partyActions: PartyActions,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = LocalBottomOverlayPadding.current + 16.dp),
    ) {
        item(key = "invite") { InviteCard(state = state, onShare = actions.onShare) }
        item(key = "party") {
            PartySection(party = state.party, offsetMillis = offsetMillis, isHost = true, actions = partyActions)
        }
        requestSection(state.requests, actions)
        memberSection(state)
        queueSection(state, hostQueue)
        item(key = "end") {
            SpringTextButton(onClick = actions.onEnd, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp)) {
                Text("End jam", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun InviteCard(state: JamState, onShare: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(DriftTheme.colors.surfaceRaised)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Your jam is open", style = MaterialTheme.typography.titleMedium)
        QrCodeImage(text = state.qrText, size = 220.dp)
        Text(
            text = state.joinCode,
            style = MaterialTheme.typography.headlineSmall,
            fontFamily = FontFamily.Monospace,
            letterSpacing = CODE_LETTER_SPACING.sp,
        )
        Text(
            text = "Scan the code with a camera app, or type it in Drift. People nearby also see your jam in their list and ask to join.",
            style = MaterialTheme.typography.bodySmall,
            color = DriftTheme.colors.textDim,
            textAlign = TextAlign.Center,
        )
        SpringOutlinedButton(onClick = onShare) { Text("Share link") }
    }
}

private fun LazyListScope.requestSection(requests: List<JamMember>, actions: JamHostActions) {
    if (requests.isEmpty()) {
        return
    }
    item(key = "requests-title") { JamSectionTitle("Waiting to join") }
    items(requests, key = { request -> "request-${request.id}" }) { request ->
        RequestRow(request = request, actions = actions, modifier = Modifier.arriving(this))
    }
}

@Composable
private fun RequestRow(request: JamMember, actions: JamHostActions, modifier: Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        JamAvatar(name = request.name, size = 44.dp, modifier = Modifier.popIn())
        Column(modifier = Modifier.weight(1f)) {
            Text(request.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            Text("Wants to join", style = MaterialTheme.typography.bodySmall, color = DriftTheme.colors.textDim)
        }
        SpringTextButton(onClick = { actions.onDecline(request.id) }) { Text("Decline") }
        SpringButton(onClick = { actions.onApprove(request.id) }) { Text("Let in") }
    }
}

private fun LazyListScope.memberSection(state: JamState) {
    item(key = "members-title") { JamSectionTitle("In the jam") }
    items(state.members, key = { member -> "member-${member.id}" }) { member ->
        JamMemberRow(member = member, isSelf = member.id == state.self.id, modifier = Modifier.arriving(this))
    }
}

private fun LazyListScope.queueSection(state: JamState, hostQueue: QueueState) {
    val rows = queueRows(hostQueue, hostNameOf(state), emptyList(), state.self.name)
    item(key = "queue-title") { JamSectionTitle("Queue") }
    if (rows.isEmpty()) {
        item(key = "queue-empty") {
            Text(
                text = "Nothing is queued yet. Anyone in the jam can add the first song.",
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
