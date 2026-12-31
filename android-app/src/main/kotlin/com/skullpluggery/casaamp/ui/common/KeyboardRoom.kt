package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.toSize
import com.skullpluggery.casaamp.theme.CasaSpace

/* A television's keyboard lies over the window, and some tell nothing of their size: the system has nothing to move the window by. */
private const val TELEVISION_KEYBOARD = 0.45f

/* Under what is typed in on a television. What is around it may keep clear of the keyboard already: only the rest is taken. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KeyboardRoom() {
    val layout = LocalWindowLayout.current
    ComingRow(visible = layout.television && WindowInsets.isImeVisible) {
        Spacer(Modifier.windowInsetsPadding(WindowInsets.ime.union(WindowInsets(bottom = layout.height * TELEVISION_KEYBOARD))))
    }
}

/* A field that is typed in shows whole, with its label and its ring: by itself only its cursor stays in view over the keyboard.
   `below` is what it keeps clear under it, as far as there is room. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Modifier.clearOfKeyboard(below: Dp = CasaSpace.small): Modifier {
    val requester = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(Size.Zero) }
    val density = LocalDensity.current
    val television = LocalWindowLayout.current.television
    val keyboard = WindowInsets.ime.getBottom(density)
    val open = keyboard > 0 || television && WindowInsets.isImeVisible
    val most = LocalShownWhole.current
    LaunchedEffect(focused, keyboard, open, most) {
        if (!focused || !open) return@LaunchedEffect
        /* A list that gets lower all at once moves in this frame to keep its focus in view, and that would end the request. */
        if (television) withFrameNanos {}
        val under = with(density) { below.toPx().coerceAtMost(most.toPx() - size.height).coerceAtLeast(0f) }
        requester.bringIntoView(Rect(0f, 0f, size.width, size.height + under))
    }
    return bringIntoViewRequester(requester).onFocusChanged { focused = it.hasFocus }.onSizeChanged { size = it.toSize() }
}
