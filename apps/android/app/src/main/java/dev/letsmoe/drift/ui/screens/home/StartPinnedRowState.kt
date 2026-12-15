package dev.letsmoe.drift.ui.screens.home

import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * A row state that keeps the row at its first item until the user drags it. A lazy list holds its
 * place by item key, so a card inserted before the first one (the emphasised recap arriving once
 * the listening facts load) would otherwise push the row to the left and cut the new first card off.
 * [firstKey] is the key of the item that leads the row.
 */
@Composable
fun rememberStartPinnedRowState(firstKey: String?): LazyListState {
    val listState = rememberLazyListState()
    var hasUserScrolled by remember { mutableStateOf(false) }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                hasUserScrolled = true
            }
        }
    }
    LaunchedEffect(firstKey) {
        if (!hasUserScrolled) {
            listState.scrollToItem(0)
        }
    }
    return listState
}
