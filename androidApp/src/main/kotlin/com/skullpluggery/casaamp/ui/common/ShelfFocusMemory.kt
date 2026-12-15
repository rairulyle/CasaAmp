package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged

/* Which shelf of a vertical list focus comes back to. As in a shelf, the focused shelf is noted without
   state and becomes the restore target only when focus leaves the shelves or a card is opened, so moving
   up and down recomposes nothing. */
class ShelfFocusMemory internal constructor(private val saved: MutableState<String?>) {
    private var focusedKey: String? = null
    private val lastShelf = FocusRequester()

    fun shelf(key: String): Modifier = Modifier
        .onFocusChanged { if (it.hasFocus) focusedKey = key }
        .then(if (key == saved.value) Modifier.focusRequester(lastShelf) else Modifier)

    fun opened(key: String) {
        saved.value = key
    }

    fun left() {
        focusedKey?.let { saved.value = it }
    }

    fun restoreTarget(focusable: Collection<String>): FocusRequester? = lastShelf.takeIf { saved.value in focusable }
}

@Composable
fun rememberShelfFocusMemory(): ShelfFocusMemory {
    val saved = rememberSaveable { mutableStateOf<String?>(null) }
    return remember { ShelfFocusMemory(saved) }
}

fun Modifier.shelfColumn(memory: ShelfFocusMemory, focusable: Collection<String>): Modifier = this
    .onFocusChanged { if (!it.hasFocus) memory.left() }
    .focusRestorer(memory.restoreTarget(focusable) ?: FocusRequester.Default)
    .focusGroup()
