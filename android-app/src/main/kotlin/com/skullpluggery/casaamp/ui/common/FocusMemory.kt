package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import com.skullpluggery.casaamp.ui.tv.library.requestOnceLaidOut

/* Which child of a list, row or grid focus comes back to, by key. The focused child is noted without
   state and becomes the saved one only when focus leaves the list or a child is opened, so moving
   within the list recomposes nothing. */
class FocusMemory internal constructor(private val saved: MutableState<String?>, private val savedPlace: MutableState<Int> = mutableIntStateOf(0)) {
    private var focusedKey: String? = null
    private var keys: List<String> = emptyList()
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
        save(key)
    }

    fun forget() {
        focusedKey = null
        saved.value = null
    }

    fun left() {
        focusedKey?.let(::save)
    }

    private fun save(key: String) {
        saved.value = key
        savedPlace.value = keys.indexOf(key).coerceAtLeast(0)
    }

    /* Once the child to come back to is not among `now`, the one that has its place is. Gives it when focus was on the lost one. */
    internal fun follow(now: List<String>): String? {
        val key = focusedKey ?: saved.value
        val place = keys.indexOf(key).takeIf { it >= 0 } ?: savedPlace.value
        keys = now
        if (key == null || now.isEmpty() || key in now) return null
        return now[place.coerceIn(now.indices)].also(::opened).takeIf { holdsFocus }
    }

    fun restorer(restoreKey: String?, fallback: FocusRequester = FocusRequester.Default): FocusRequester =
        if (restoreKey != null) target else fallback
}

@Composable
fun rememberFocusMemory(): FocusMemory {
    val saved = rememberSaveable { mutableStateOf<String?>(null) }
    val savedPlace = rememberSaveable { mutableIntStateOf(0) }
    return remember { FocusMemory(saved, savedPlace) }
}

/* For a list whose children, `keys`, can go while it shows, before `savedKey` is asked for. Empty while they are not known. */
@Composable
fun FocusMemory.Follows(keys: List<String>) {
    val taken = remember(keys) { follow(keys) }
    LaunchedEffect(taken) { if (taken != null) restorer(taken).requestOnceLaidOut() }
}

/* A lazy list keeps the item that was its first one in view where new ones came in front of it, so whoever stands at the start
   would not see them. Unless a remote is on an item there, which then stays where it is. */
@Composable
fun StaysAtStart(keys: List<String>, memory: FocusMemory, first: () -> Pair<Int, Int>, toStart: () -> Unit) {
    val shown = remember { mutableListOf(keys) }
    SideEffect {
        if (shown.single() === keys) return@SideEffect
        shown[0] = keys
        if (first() == 0 to 0 && !memory.holdsFocus) toStart()
    }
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
