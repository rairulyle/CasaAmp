package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.tv.material3.ClickableSurfaceBorder
import androidx.tv.material3.ClickableSurfaceColors
import androidx.tv.material3.ClickableSurfaceScale
import androidx.tv.material3.ClickableSurfaceShape
import androidx.tv.material3.Surface
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/* A finger that starts a scroll rests on something first, which must not light up. */
private val pressShownAfter = 60.milliseconds
private val pressShownFor = 80.milliseconds
private val confirmWindow = 5.seconds

/* Whether the last input was a finger. The one rule for focus follows from it: by touch only text fields take focus, so
   no ring stays behind and nothing opens, closes or is chosen by focus; the first key press brings focus back. A TV
   never counts as touched. */
@Composable
fun byTouch(): Boolean = !LocalWindowLayout.current.television && LocalInputModeManager.current.inputMode == InputMode.Touch

@Composable
fun Modifier.focusedByKeysOnly(): Modifier = if (byTouch()) focusProperties { canFocus = false } else this

/* A TV Material Surface that a finger can press as well: that library's own answers only the OK key. `onHold` is for
   the finger alone; a held OK is `clickOrHold`'s. */
@Composable
fun CasaSurface(
    onClick: () -> Unit,
    shape: ClickableSurfaceShape,
    colors: ClickableSurfaceColors,
    border: ClickableSurfaceBorder,
    scale: ClickableSurfaceScale,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onHold: (() -> Unit)? = null,
    interactions: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable BoxScope.() -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.focusedByKeysOnly().then(modifier).tappable(interactions, enabled, onClick, onHold),
        enabled = enabled,
        shape = shape,
        colors = colors,
        border = border,
        scale = scale,
        interactionSource = interactions,
        content = content,
    )
}

@Composable
internal fun Modifier.tappable(interactions: MutableInteractionSource, enabled: Boolean, onTap: () -> Unit, onHold: (() -> Unit)? = null): Modifier {
    if (!enabled) return this
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onHold)
    val haptics = LocalHapticFeedback.current
    return pointerInput(interactions, onHold != null) {
        detectTapGestures(
            onPress = { at ->
                val press = PressInteraction.Press(at)
                coroutineScope {
                    val showing = launch {
                        delay(pressShownAfter)
                        interactions.emit(press)
                    }
                    val released = tryAwaitRelease()
                    if (!showing.isCompleted) {
                        showing.cancel()
                        if (!released) return@coroutineScope
                        interactions.emit(press)
                        delay(pressShownFor)
                    }
                    interactions.emit(if (released) PressInteraction.Release(press) else PressInteraction.Cancel(press))
                }
            },
            onLongPress = if (onHold == null) {
                null
            } else {
                {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    hold?.invoke()
                }
            },
            onTap = { tap() },
        )
    }
}

/* Tells of every finger put down, before what is under it reacts. */
fun Modifier.onTouched(action: () -> Unit): Modifier = pointerInput(action) {
    awaitPointerEventScope {
        while (true) if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) action()
    }
}

/* Whether a second press is awaited. With keys, moving on takes the question back; by touch, time does. */
@Composable
fun rememberConfirming(vararg keys: Any?): MutableState<Boolean> {
    val confirming = remember(*keys) { mutableStateOf(false) }
    val touch = byTouch()
    LaunchedEffect(confirming.value, touch) {
        if (!touch || !confirming.value) return@LaunchedEffect
        delay(confirmWindow)
        confirming.value = false
    }
    return confirming
}
