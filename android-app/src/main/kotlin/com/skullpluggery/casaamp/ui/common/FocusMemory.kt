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

/* Which child of a list, row or grid focus comes back to, by key. The focused child is noted without
   state and becomes the saved one only when focus leaves the list or a child is opened, so moving
   within the list recomposes nothing. */
class FocusMemory internal constructor(private val saved: MutableState<String?>) {
    private var focusedKey: String? = null
    private val target = FocusRequester()

    var holdsFocus = false
        internal set

    fun savedKey(isShown: (String) -> Boolean): String? = saved.value?.takeIf(isShown)

    /* `leftAs` is where focus comes back to when it left from this child without opening it. */
    fun child(key: String, restoreKey: String?, leftAs: String = key): Modifier = Modifier
        .onFocusChanged { if (it.hasFocus) focused(leftAs) }
        .then(if (key == restoreKey) Modifier.focusRequester(target) else Modifier)

    fun focused(key: String) {
        focusedKey = key
    }

    fun opened(key: String) {
        focusedKey = key
        saved.value = key
    }

    fun forget() {
        focusedKey = null
        saved.value = null
    }

    fun left() {
        focusedKey?.let { saved.value = it }
    }

    fun restorer(restoreKey: String?, fallback: FocusRequester = FocusRequester.Default): FocusRequester =
        if (restoreKey != null) target else fallback
}

@Composable
fun rememberFocusMemory(): FocusMemory {
    val saved = rememberSaveable { mutableStateOf<String?>(null) }
    return remember { FocusMemory(saved) }
}

/* For the list itself: focus coming back goes to the child keyed `restoreKey`, or to `fallback` when there is none. */
fun Modifier.remembersFocus(memory: FocusMemory, restoreKey: String?, fallback: FocusRequester = FocusRequester.Default): Modifier = this
    .onFocusChanged {
        memory.holdsFocus = it.hasFocus
        if (!it.hasFocus) memory.left()
    }
    .focusRestorer(memory.restorer(restoreKey, fallback))
    .focusGroup()

/* A list that opens in place closes when focus leaves it. The group's first focus callback, on attach, reports no
   focus: only a loss after focus was inside closes it. */
fun closesOnFocusChange(hadFocus: Boolean, hasFocus: Boolean): Boolean = hadFocus && !hasFocus
