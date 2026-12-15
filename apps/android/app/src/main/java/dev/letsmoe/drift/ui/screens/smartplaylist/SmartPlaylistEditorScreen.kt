package dev.letsmoe.drift.ui.screens.smartplaylist

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import dev.letsmoe.drift.core.model.MAXIMUM_SMART_LIMIT
import dev.letsmoe.drift.core.model.SmartConditionKind
import dev.letsmoe.drift.core.model.SmartMatch
import dev.letsmoe.drift.core.model.SmartSort
import dev.letsmoe.drift.ui.LocalBottomOverlayPadding
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.appViewModel
import dev.letsmoe.drift.ui.components.ActionRow
import dev.letsmoe.drift.ui.components.DetailTopBar
import dev.letsmoe.drift.ui.components.DriftChip
import dev.letsmoe.drift.ui.components.FloatingSheet
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.formatSongCount
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.replaceEditorWithSmartPlaylist
import dev.letsmoe.drift.ui.showToastOnFailure
import dev.letsmoe.drift.ui.theme.DriftTheme
import kotlinx.coroutines.launch

private const val COUNT_ANIMATION_MS = 220
private const val ROW_ANIMATION_MS = 260
private val KIND_SHEET_MAX_HEIGHT = 480.dp
private val LimitChoices = listOf(25, 50, 100, 250, MAXIMUM_SMART_LIMIT)

/** Writes the rules of a smart playlist, new or existing, with a live count of the songs they select. */
@Composable
fun SmartPlaylistEditorScreen(playlistId: String?, modifier: Modifier = Modifier) {
    val viewModel = appViewModel(key = playlistId.orEmpty()) { container ->
        SmartPlaylistEditorViewModel(container.core, container.libraryState, playlistId)
    }
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val loadError by viewModel.loadError.collectAsStateWithLifecycle()
    val navController = LocalNavController.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isSaving by remember { mutableStateOf(false) }
    var isPickingKind by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        DetailTopBar(title = editorTitle(viewModel.isEditing), onBack = { navController.popBackStack() }) {
            TextButton(
                enabled = draft.isReady && !isSaving && !isLoading,
                onClick = {
                    isSaving = true
                    scope.launch {
                        showToastOnFailure(context) { finishSaving(viewModel, navController) }
                        isSaving = false
                    }
                },
            ) { Text("Save") }
        }
        MatchCountBar(viewModel = viewModel, isLoading = isLoading, loadError = loadError)
        EditorList(viewModel = viewModel, onAddCondition = { isPickingKind = true })
    }

    if (isPickingKind) {
        ConditionKindSheet(
            onPick = { kind -> viewModel.addCondition(kind) },
            onDismiss = { isPickingKind = false },
        )
    }
}

private fun editorTitle(isEditing: Boolean): String {
    if (isEditing) {
        return "Edit rules"
    }
    return "New smart playlist"
}

private suspend fun finishSaving(viewModel: SmartPlaylistEditorViewModel, navController: NavController) {
    val savedId = viewModel.save()
    if (viewModel.isEditing) {
        navController.popBackStack()
        return
    }
    navController.replaceEditorWithSmartPlaylist(savedId)
}

/** "42 songs match", the number rolling when it changes; says what is missing while a row is unfinished. */
@Composable
private fun MatchCountBar(viewModel: SmartPlaylistEditorViewModel, isLoading: Boolean, loadError: String) {
    val count by viewModel.matchCount.collectAsStateWithLifecycle()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = DriftIcons.Sparkle.filled,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        AnimatedContent(
            targetState = countText(count, isLoading, loadError),
            transitionSpec = {
                (slideInVertically(tween(COUNT_ANIMATION_MS)) { height -> height / 2 } + fadeIn(tween(COUNT_ANIMATION_MS)))
                    .togetherWith(
                        slideOutVertically(tween(COUNT_ANIMATION_MS)) { height -> -height / 2 } +
                            fadeOut(tween(COUNT_ANIMATION_MS)),
                    )
                    .using(SizeTransform(clip = false))
            },
            label = "matchCount",
        ) { text ->
            Text(text = text, style = MaterialTheme.typography.titleSmall)
        }
    }
}

private fun countText(count: Int?, isLoading: Boolean, loadError: String): String {
    if (loadError.isNotEmpty()) {
        return loadError
    }
    if (isLoading) {
        return "Loading rules"
    }
    if (count == null) {
        return "Finish the outlined rows to see matches"
    }
    return "${formatSongCount(count)} match"
}

@Composable
private fun EditorList(viewModel: SmartPlaylistEditorViewModel, onAddCondition: () -> Unit) {
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val playlists by viewModel.libraryState.playlists.collectAsStateWithLifecycle()

    LazyColumn(contentPadding = PaddingValues(bottom = LocalBottomOverlayPadding.current + 16.dp)) {
        item(key = "name") {
            OutlinedTextField(
                value = draft.name,
                onValueChange = viewModel::setName,
                singleLine = true,
                label = { Text("Name") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        item(key = "match") {
            AnimatedVisibility(
                visible = draft.conditions.size > 1,
                enter = expandVertically(tween(ROW_ANIMATION_MS)) + fadeIn(tween(ROW_ANIMATION_MS)),
                exit = shrinkVertically(tween(ROW_ANIMATION_MS)) + fadeOut(tween(ROW_ANIMATION_MS)),
            ) {
                MatchChoice(match = draft.match, onPick = viewModel::setMatch)
            }
        }
        item(key = "conditions-title") { SectionTitle("Conditions") }
        items(draft.conditions, key = { row -> row.key }) { row ->
            ConditionCard(
                rowKey = row.key,
                condition = row.condition,
                playlists = playlists,
                onChange = { condition -> viewModel.updateCondition(row.key, condition) },
                onChangeKind = { kind -> viewModel.changeKind(row.key, kind) },
                onRemove = { viewModel.removeCondition(row.key) },
                modifier = Modifier.animateItem(),
            )
        }
        item(key = "add-condition") {
            AddConditionButton(onClick = onAddCondition, modifier = Modifier.animateItem())
        }
        item(key = "sort-title") { SectionTitle("Order") }
        item(key = "sort") {
            ChoiceRow(
                choices = SmartSort.entries,
                selected = draft.sort,
                label = { sort -> sortLabel(sort) },
                onPick = viewModel::setSort,
            )
        }
        item(key = "limit-title") { SectionTitle("Up to") }
        item(key = "limit") {
            ChoiceRow(
                choices = limitChoicesFor(draft.limit),
                selected = draft.limit,
                label = { limit -> formatSongCount(limit) },
                onPick = viewModel::setLimit,
            )
        }
    }
}

// A limit that came from a preset (or an older edit) stays visible next to the usual choices.
private fun limitChoicesFor(current: Int): List<Int> = (LimitChoices + current).distinct().sorted()

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
private fun MatchChoice(match: SmartMatch, onPick: (SmartMatch) -> Unit) {
    Row(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Match", style = MaterialTheme.typography.bodyMedium, color = DriftTheme.colors.textMuted)
        DriftChip(label = "All conditions", isSelected = match == SmartMatch.All, onClick = { onPick(SmartMatch.All) })
        DriftChip(label = "Any condition", isSelected = match == SmartMatch.Any, onClick = { onPick(SmartMatch.Any) })
    }
}

@Composable
private fun <Choice> ChoiceRow(
    choices: List<Choice>,
    selected: Choice,
    label: (Choice) -> String,
    onPick: (Choice) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(choices) { choice ->
            DriftChip(label = label(choice), isSelected = choice == selected, onClick = { onPick(choice) })
        }
    }
}

@Composable
private fun AddConditionButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .pressScaleClickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(DriftIcons.Add.outline, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text("Add condition", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun ConditionKindSheet(
    onPick: (SmartConditionKind) -> Unit,
    onDismiss: () -> Unit,
) {
    FloatingSheet(onDismiss = onDismiss) { dismiss ->
        Text(
            text = "Add condition",
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        Column(modifier = Modifier.fillMaxWidth().heightIn(max = KIND_SHEET_MAX_HEIGHT).verticalScroll(rememberScrollState())) {
            for (kind in SmartConditionKind.entries) {
                ActionRow(
                    icon = DriftIcons.Add,
                    label = conditionKindLabel(kind),
                    onClick = {
                        onPick(kind)
                        dismiss()
                    },
                )
            }
        }
    }
}
