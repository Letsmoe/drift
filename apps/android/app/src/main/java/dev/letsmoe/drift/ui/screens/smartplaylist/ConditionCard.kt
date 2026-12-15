package dev.letsmoe.drift.ui.screens.smartplaylist

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.core.model.PlaylistSummary
import dev.letsmoe.drift.core.model.SmartCondition
import dev.letsmoe.drift.core.model.SmartConditionKind
import dev.letsmoe.drift.core.model.SmartTarget
import dev.letsmoe.drift.ui.components.DriftChip
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.theme.DriftTheme

private const val CARD_ANIMATION_MS = 220
private const val SECONDS_PER_MINUTE = 60
private const val MAX_DIGITS = 4
private const val UNFINISHED_OUTLINE_ALPHA = 0.7f
private val NumberFieldWidth = 96.dp

/**
 * One condition of the editor: its kind (tap to pick another), the fields that kind needs and a
 * remove button. A row that is not finished gets a red outline until it is.
 */
@Composable
fun ConditionCard(
    rowKey: Long,
    condition: SmartCondition,
    playlists: List<PlaylistSummary>,
    onChange: (SmartCondition) -> Unit,
    onChangeKind: (SmartConditionKind) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val outline by animateColorAsState(
        targetValue = outlineFor(isComplete(condition)),
        animationSpec = tween(CARD_ANIMATION_MS),
        label = "conditionOutline",
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .animateContentSize(tween(CARD_ANIMATION_MS))
            .clip(RoundedCornerShape(16.dp))
            .background(DriftTheme.colors.surfaceRaised)
            .border(width = 1.dp, color = outline, shape = RoundedCornerShape(16.dp))
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            KindPicker(kind = condition.kind, onPick = onChangeKind, modifier = Modifier.weight(1f))
            IconButton(onClick = onRemove) {
                Icon(DriftIcons.Close.outline, contentDescription = "Remove condition", tint = DriftTheme.colors.textMuted)
            }
        }
        Box(modifier = Modifier.padding(end = 12.dp)) {
            ConditionFields(
                rowKey = rowKey,
                condition = condition,
                playlists = playlists,
                onChange = onChange,
            )
        }
    }
}

@Composable
private fun outlineFor(isComplete: Boolean): Color {
    if (isComplete) {
        return DriftTheme.colors.border
    }
    return MaterialTheme.colorScheme.error.copy(alpha = UNFINISHED_OUTLINE_ALPHA)
}

@Composable
private fun KindPicker(kind: SmartConditionKind, onPick: (SmartConditionKind) -> Unit, modifier: Modifier = Modifier) {
    var isOpen by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .pressScaleClickable(onClick = { isOpen = true })
                .padding(vertical = 10.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(text = conditionKindLabel(kind), style = MaterialTheme.typography.titleSmall)
            Icon(
                imageVector = DriftIcons.ChevronDown.outline,
                contentDescription = "Change condition",
                tint = DriftTheme.colors.textMuted,
                modifier = Modifier.size(16.dp),
            )
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            for (candidate in SmartConditionKind.entries) {
                DropdownMenuItem(
                    text = { Text(conditionKindLabel(candidate)) },
                    onClick = {
                        isOpen = false
                        if (candidate != kind) {
                            onPick(candidate)
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun ConditionFields(
    rowKey: Long,
    condition: SmartCondition,
    playlists: List<PlaylistSummary>,
    onChange: (SmartCondition) -> Unit,
) {
    when (fieldOf(condition.kind)) {
        ConditionField.None -> Unit
        ConditionField.Days -> NumberField(
            fieldKey = "$rowKey-${condition.kind}-days",
            value = condition.days,
            suffix = "days",
            onValue = { days -> onChange(condition.copy(days = days)) },
        )
        ConditionField.CountWithinDays -> CountWithinDaysFields(rowKey, condition, onChange)
        ConditionField.Name -> NameField(rowKey, condition, onChange)
        ConditionField.Minutes -> NumberField(
            fieldKey = "$rowKey-${condition.kind}-minutes",
            value = condition.seconds / SECONDS_PER_MINUTE,
            suffix = "minutes",
            onValue = { minutes -> onChange(condition.copy(seconds = minutes * SECONDS_PER_MINUTE)) },
        )
        ConditionField.Playlist -> PlaylistField(condition, playlists, onChange)
    }
}

@Composable
private fun CountWithinDaysFields(rowKey: Long, condition: SmartCondition, onChange: (SmartCondition) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberField(
            fieldKey = "$rowKey-${condition.kind}-count",
            value = condition.count,
            suffix = "times",
            onValue = { count -> onChange(condition.copy(count = count)) },
        )
        NumberField(
            fieldKey = "$rowKey-${condition.kind}-days",
            value = condition.days,
            suffix = "days back, 0 for ever",
            onValue = { days -> onChange(condition.copy(days = days)) },
        )
    }
}

@Composable
private fun NameField(rowKey: Long, condition: SmartCondition, onChange: (SmartCondition) -> Unit) {
    var label = "Artist name"
    if (condition.kind == SmartConditionKind.AlbumIs) {
        label = "Album name"
    }
    var text by remember(rowKey, condition.kind) { mutableStateOf(condition.target?.name.orEmpty()) }
    OutlinedTextField(
        value = text,
        onValueChange = { typed ->
            text = typed
            onChange(condition.copy(target = SmartTarget(name = typed)))
        },
        singleLine = true,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
    )
}

/** A whole number with a unit after it; typing nothing counts as 0, which the core rejects where it needs a number. */
@Composable
private fun NumberField(fieldKey: String, value: Int, suffix: String, onValue: (Int) -> Unit) {
    var text by remember(fieldKey) { mutableStateOf(value.toString()) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { typed ->
                val digits = typed.filter { character -> character.isDigit() }.take(MAX_DIGITS)
                text = digits
                onValue(digits.toIntOrNull() ?: 0)
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.width(NumberFieldWidth),
        )
        Text(text = suffix, style = MaterialTheme.typography.bodyMedium, color = DriftTheme.colors.textMuted)
    }
}

@Composable
private fun PlaylistField(condition: SmartCondition, playlists: List<PlaylistSummary>, onChange: (SmartCondition) -> Unit) {
    if (playlists.isEmpty()) {
        Text(
            text = "You have no playlists yet.",
            style = MaterialTheme.typography.bodyMedium,
            color = DriftTheme.colors.textDim,
        )
        return
    }
    val selectedId = condition.target?.id.orEmpty()
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(playlists, key = { playlist -> playlist.id }) { playlist ->
            DriftChip(
                label = playlist.name,
                isSelected = playlist.id == selectedId,
                onClick = { onChange(condition.copy(target = SmartTarget(id = playlist.id, name = playlist.name))) },
            )
        }
    }
}
