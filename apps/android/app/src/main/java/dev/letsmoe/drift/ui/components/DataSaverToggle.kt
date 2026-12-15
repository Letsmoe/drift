package dev.letsmoe.drift.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.theme.DriftTheme

/** The quick switch for data saver: a leaf that is outlined and muted while off, filled in the accent while on. */
@Composable
fun DataSaverButton(modifier: Modifier = Modifier) {
    val settings = LocalAppContainer.current.settings
    val isOn by settings.dataSaver.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    var tint = DriftTheme.colors.textMuted
    if (isOn) {
        tint = MaterialTheme.colorScheme.primary
    }

    IconButton(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            settings.setDataSaver(!isOn)
        },
        modifier = modifier,
    ) {
        Icon(
            imageVector = DriftIcons.DataSaver.select(isOn),
            contentDescription = dataSaverDescription(isOn),
            tint = tint,
        )
    }
}

/** A small leaf that tells data saver is on; draws nothing while it is off. */
@Composable
fun DataSaverMark(isOn: Boolean, modifier: Modifier = Modifier) {
    if (!isOn) {
        return
    }
    Icon(
        imageVector = DriftIcons.DataSaver.filled,
        contentDescription = "Data saver is on",
        tint = MaterialTheme.colorScheme.primary,
        modifier = modifier.size(14.dp),
    )
}

/** What a screen reader says for the quick switch. */
fun dataSaverDescription(isOn: Boolean): String {
    if (isOn) {
        return "Data saver is on. Turn it off"
    }
    return "Data saver is off. Turn it on"
}
