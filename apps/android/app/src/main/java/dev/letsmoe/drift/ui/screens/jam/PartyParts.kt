package dev.letsmoe.drift.ui.screens.jam

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.JamMemberSync
import dev.letsmoe.drift.core.model.JamParty
import dev.letsmoe.drift.jam.SyncTone
import dev.letsmoe.drift.jam.formatMillis
import dev.letsmoe.drift.jam.offsetLabel
import dev.letsmoe.drift.jam.syncToneOf
import dev.letsmoe.drift.playback.party.MAX_MANUAL_OFFSET_MILLIS
import dev.letsmoe.drift.playback.party.snapOffset
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing
import dev.letsmoe.drift.ui.screens.importing.SpringOutlinedButton
import dev.letsmoe.drift.ui.theme.Danger
import dev.letsmoe.drift.ui.theme.DriftTheme

private const val SECTION_IN_MS = 320
private const val SECTION_OUT_MS = 140
private const val LABEL_IN_MS = 240
private const val LABEL_OUT_MS = 120
private const val DOT_COLOR_MS = 400
private const val HALF = 0.5f

private val SyncGood = Color(0xFF34D399)
private val SyncFair = Color(0xFFFBBF24)

/** What the party speaker's controls do; the host's toggle is only shown to the host. */
internal class PartyActions(
    val onPartyChange: (Boolean) -> Unit,
    val onTick: () -> Unit,
    val onOffsetChange: (Int) -> Unit,
)

/** The host's switch for the party speaker, and below it, once it is on, this phone's tuning. */
@Composable
internal fun PartySection(
    party: JamParty,
    offsetMillis: Int,
    isHost: Boolean,
    actions: PartyActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (isHost) {
            PartySwitchCard(enabled = party.enabled, onChange = actions.onPartyChange)
        }
        AnimatedVisibility(
            visible = party.enabled,
            enter = fadeIn(tween(SECTION_IN_MS, easing = EmphasizedEasing)) + expandVertically(tween(SECTION_IN_MS, easing = EmphasizedEasing)),
            exit = fadeOut(tween(SECTION_OUT_MS)) + shrinkVertically(tween(SECTION_OUT_MS)),
        ) {
            PartyTuningCard(party = party, offsetMillis = offsetMillis, actions = actions)
        }
    }
}

@Composable
private fun PartySwitchCard(enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(DriftTheme.colors.surfaceRaised)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Party speaker", style = MaterialTheme.typography.titleMedium)
            Text(
                text = partySwitchDetail(enabled),
                style = MaterialTheme.typography.bodySmall,
                color = DriftTheme.colors.textDim,
            )
        }
        Switch(checked = enabled, onCheckedChange = onChange)
    }
}

private fun partySwitchDetail(enabled: Boolean): String {
    if (enabled) {
        return "Every phone in the jam plays the song together, like one big speaker."
    }
    return "Off: only your phone plays. Turn it on and every phone in the jam plays in sync."
}

@Composable
private fun PartyTuningCard(party: JamParty, offsetMillis: Int, actions: PartyActions) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(DriftTheme.colors.surfaceRaised)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("This phone", style = MaterialTheme.typography.titleMedium)
        Text(
            text = tuningReadout(party),
            style = MaterialTheme.typography.bodySmall,
            color = DriftTheme.colors.textDim,
        )
        OffsetSlider(offsetMillis = offsetMillis, onChange = actions.onOffsetChange)
        Text(
            text = "Pause the music, press Tick test and listen: every phone clicks at the same moments. " +
                "Move the slider until the clicks of this phone and the others sound as one.",
            style = MaterialTheme.typography.bodySmall,
            color = DriftTheme.colors.textDim,
        )
        SpringOutlinedButton(onClick = actions.onTick) { Text("Tick test") }
    }
}

private fun tuningReadout(party: JamParty): String {
    val delay = "Output delay ${formatMillis(party.outputDelayMillis)}"
    if (!party.clock.synced) {
        return "$delay. Syncing the clock with the host."
    }
    return "$delay. Clock accurate to ${formatMillis(party.clock.uncertaintyMillis)}."
}

@Composable
private fun OffsetSlider(offsetMillis: Int, onChange: (Int) -> Unit) {
    Column {
        AnimatedContent(
            targetState = offsetLabel(offsetMillis),
            transitionSpec = {
                (fadeIn(tween(LABEL_IN_MS, easing = EmphasizedEasing)) + slideInVertically { height -> height / 3 }) togetherWith
                    (fadeOut(tween(LABEL_OUT_MS)) + slideOutVertically { height -> -height / 3 })
            },
            label = "partyOffsetLabel",
        ) { label ->
            Text(label, style = MaterialTheme.typography.bodyMedium)
        }
        Slider(
            value = offsetMillis.toFloat(),
            onValueChange = { value -> onChange(snapOffset(value)) },
            valueRange = -MAX_MANUAL_OFFSET_MILLIS.toFloat()..MAX_MANUAL_OFFSET_MILLIS.toFloat(),
        )
    }
}

/** A small dot that runs from red through yellow to green as a phone gets better in step with the host. */
@Composable
internal fun SyncDot(sync: JamMemberSync?, modifier: Modifier = Modifier) {
    val color by animateColorAsState(
        targetValue = syncColor(sync),
        animationSpec = tween(DOT_COLOR_MS, easing = EmphasizedEasing),
        label = "syncDot",
    )
    Box(modifier = modifier.size(10.dp).clip(CircleShape).background(color))
}

@Composable
private fun syncColor(sync: JamMemberSync?): Color {
    if (syncToneOf(sync) == SyncTone.Unknown || sync == null) {
        return DriftTheme.colors.textDim
    }
    val quality = sync.quality.toFloat().coerceIn(0f, 1f)
    if (quality >= HALF) {
        return lerp(SyncFair, SyncGood, (quality - HALF) / HALF)
    }
    return lerp(Danger, SyncFair, quality / HALF)
}
