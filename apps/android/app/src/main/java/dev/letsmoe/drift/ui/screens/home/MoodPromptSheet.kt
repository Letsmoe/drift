package dev.letsmoe.drift.ui.screens.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.ui.components.FloatingSheet
import dev.letsmoe.drift.ui.screens.importing.SpringButton
import dev.letsmoe.drift.ui.theme.DriftTheme

/** Asks for a mood in words and hands it to [onSubmit]; the keyboard is up as the sheet opens. */
@Composable
fun MoodPromptSheet(onDismiss: () -> Unit, onSubmit: (String) -> Unit) {
    var phrase by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    FloatingSheet(onDismiss = onDismiss) { dismiss ->
        Column(
            modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Describe a mood", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "A feeling, a weather, a place or a decade. Drift builds a mix from your taste and YouTube Music.",
                style = MaterialTheme.typography.bodySmall,
                color = DriftTheme.colors.textMuted,
            )
            OutlinedTextField(
                value = phrase,
                onValueChange = { text -> phrase = text },
                placeholder = { Text("rainy sunday, 80s road trip, focus") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { submit(phrase, dismiss, onSubmit) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            )
            SpringButton(
                onClick = { submit(phrase, dismiss, onSubmit) },
                enabled = phrase.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Make a mix")
            }
        }
    }
}

private fun submit(phrase: String, dismiss: () -> Unit, onSubmit: (String) -> Unit) {
    if (phrase.isBlank()) {
        return
    }
    dismiss()
    onSubmit(phrase.trim())
}
