package com.skullpluggery.casaamp.ui.common

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.tv.material3.ClickableSurfaceBorder
import androidx.tv.material3.ClickableSurfaceColors
import androidx.tv.material3.ClickableSurfaceScale
import androidx.tv.material3.ClickableSurfaceShape
import androidx.tv.material3.Surface
import kotlin.time.Duration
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

private val LocalPointerUsed = staticCompositionLocalOf<State<Boolean>> { mutableStateOf(false) }

/* Whether the last input was a finger or a mouse. A mouse leaves Android's touch mode, so with one focus works as with
   keys. */
@Composable
fun byPointer(): Boolean = byTouch() || LocalPointerUsed.current.value

/* Whether to show what only a pointer can press. A TV shows what its remote needs, whatever points at it. */
@Composable
fun showsPointerControls(): Boolean = !LocalWindowLayout.current.television && byPointer()

/* Around the whole app: notes whether a pointer or a key was used last. */
@Composable
fun PointerUse(content: @Composable () -> Unit) {
    val used = remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(used) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        used.value = true
                    }
                }
            }
            .onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown) used.value = false
                false
            },
    ) {
        CompositionLocalProvider(LocalPointerUsed provides used, content = content)
    }
}

@Composable
fun Modifier.focusedByKeysOnly(): Modifier = if (byTouch()) focusProperties { canFocus = false } else this

/* A TV Material Surface that a finger can press as well: that library's own answers only the OK key. `onHold` is for
   the finger alone; a held OK is `clickOrHold`'s. Without `pressable` a finger goes through it to what is behind. */
@Composable
fun CasaSurface(
    onClick: () -> Unit,
    shape: ClickableSurfaceShape,
    colors: ClickableSurfaceColors,
    border: ClickableSurfaceBorder,
    scale: ClickableSurfaceScale,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    pressable: Boolean = true,
    onHold: (() -> Unit)? = null,
    interactions: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable BoxScope.() -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.focusedByKeysOnly().then(modifier).tappable(interactions, enabled && pressable, onClick, onHold),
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
                showPress(interactions, PressInteraction.Press(at)) { tryAwaitRelease() }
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

/* What lights up goes out again even when the press is cut short: the control was disabled, or its gestures began anew. */
internal suspend fun showPress(interactions: MutableInteractionSource, press: PressInteraction.Press, awaitRelease: suspend () -> Boolean) = coroutineScope {
    var shown = false
    var released = false
    val show = { shown = interactions.tryEmit(press) }
    try {
        val showing = launch {
            delay(pressShownAfter)
            show()
        }
        released = awaitRelease()
        showing.cancel()
        if (released && !shown) {
            show()
            delay(pressShownFor)
        }
    } finally {
        if (shown) interactions.tryEmit(if (released) PressInteraction.Release(press) else PressInteraction.Cancel(press))
    }
}

/* Scrolls what a finger chose at the edge of a row wholly into view, as focus does for keys, with the start of what
   stands next to it: else nothing would tell that the row goes on. */
@Composable
fun Modifier.shownWhenChosen(chosen: Boolean): Modifier {
    if (!showsPointerControls()) return this
    val requester = remember { BringIntoViewRequester() }
    val beside = with(LocalDensity.current) { TouchTarget.toPx() }
    var size by remember { mutableStateOf(Size.Zero) }
    LaunchedEffect(chosen, size) { if (chosen && size != Size.Zero) requester.bringIntoView(Rect(-beside, 0f, size.width + beside, size.height)) }
    return bringIntoViewRequester(requester).onSizeChanged { size = it.toSize() }
}

/* Tells of every finger put down, before what is under it reacts. */
fun Modifier.onTouched(action: () -> Unit): Modifier = pointerInput(action) {
    awaitPointerEventScope {
        while (true) if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) action()
    }
}

/* An action that asks first: the first press asks, the second one, if it is not the same quick double press, does it. */
class Confirming(private val now: () -> Long = SystemClock::uptimeMillis) {
    var asking by mutableStateOf(false)
        private set
    private var askedAt = 0L

    /* Whether this press is the answer. */
    fun press(): Boolean {
        val at = now()
        if (asking) return (at - askedAt >= DOUBLE_PRESS_MILLIS).also { if (it) asking = false }
        asking = true
        askedAt = at
        return false
    }

    fun drop() {
        asking = false
    }
}

private const val DOUBLE_PRESS_MILLIS = 500L

/* How far, as a part of its size, or how fast in a second a finger swipes something away. */
internal const val DISMISS_FRACTION = 0.3f
internal val dismissSpeed = 800.dp

/* A whole screen that a finger pulls down to leave, as Back does. */
@Composable
fun Modifier.pulledDown(onAway: () -> Unit): Modifier {
    val layout = LocalWindowLayout.current
    if (layout.television) return this
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val pulled = remember { Animatable(0f) }
    return graphicsLayer { translationY = pulled.value }.draggable(
        orientation = Orientation.Vertical,
        state = rememberDraggableState { by -> scope.launch { pulled.snapTo((pulled.value + by).coerceAtLeast(0f)) } },
        onDragStopped = { speed ->
            val away = with(density) { pulled.value > layout.height.toPx() * DISMISS_FRACTION || (pulled.value > 0f && speed > dismissSpeed.toPx()) }
            if (away) onAway() else pulled.animateTo(0f)
        },
    )
}

/* The question goes by itself after `window`. By default only a pointer needs that: with keys, moving on takes it back. */
@Composable
fun rememberConfirming(key: Any? = null, window: Duration? = confirmWindow.takeIf { byPointer() }): Confirming {
    val confirming = remember(key) { Confirming() }
    LaunchedEffect(confirming, confirming.asking, window) {
        if (window == null || !confirming.asking) return@LaunchedEffect
        delay(window)
        confirming.drop()
    }
    return confirming
}
