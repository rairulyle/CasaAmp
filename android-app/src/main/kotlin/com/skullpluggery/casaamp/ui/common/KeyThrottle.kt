package com.skullpluggery.casaamp.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

internal val confirmKeys = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter)

/* A held key auto-repeats about 20 times a second; acting on each repeat floods the server, so the
   first press always acts and repeats act at most once per interval. */
class KeyThrottle(private val intervalMillis: Long) {
    private var lastAt = 0L

    fun accepts(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        val native = event.nativeKeyEvent
        if (native.repeatCount > 0 && native.eventTime - lastAt < intervalMillis) return false
        lastAt = native.eventTime
        return true
    }
}

@Composable
fun rememberKeyThrottle(intervalMillis: Long): KeyThrottle = remember(intervalMillis) { KeyThrottle(intervalMillis) }

fun Modifier.repeatingClick(throttle: KeyThrottle, onClick: () -> Unit): Modifier =
    onPreviewKeyEvent { event ->
        if (event.key !in confirmKeys) return@onPreviewKeyEvent false
        if (throttle.accepts(event)) onClick()
        true
    }

enum class PressEnd { Click, Hold }

/* A press ends as a hold at its first key repeat, or as a click when the key goes up before that. What belongs to a
   press that began elsewhere is neither. */
class PressWatch {
    private var pressed = false

    fun down(repeat: Int): PressEnd? {
        if (repeat == 0) pressed = true
        if (repeat == 0 || !pressed) return null
        pressed = false
        return PressEnd.Hold
    }

    fun up(): PressEnd? = PressEnd.Click.takeIf { pressed }.also { pressed = false }
}

/* Takes OK over from the Surface it is on. The Surface's own long press waits for a release that goes to the window the
   hold opened, and would then swallow the next click. */
@Composable
fun Modifier.clickOrHold(onClick: () -> Unit, onHold: () -> Unit): Modifier {
    val watch = remember { PressWatch() }
    return onPreviewKeyEvent { event ->
        if (event.key !in confirmKeys) return@onPreviewKeyEvent false
        when (if (event.type == KeyEventType.KeyDown) watch.down(event.nativeKeyEvent.repeatCount) else watch.up()) {
            PressEnd.Click -> onClick()
            PressEnd.Hold -> onHold()
            null -> Unit
        }
        true
    }
}

/* For what a press opened, a window or a list that takes focus in one: the rest of that press, its repeats and its
   release, is not its own. A Surface clicks on a release alone. */
@Composable
fun Modifier.ignoresPressFromBefore(): Modifier {
    val presses = remember { OwnPresses() }
    return onPreviewKeyEvent { event ->
        event.key in confirmKeys && !presses.own(down = event.type == KeyEventType.KeyDown, repeat = event.nativeKeyEvent.repeatCount)
    }
}

class OwnPresses {
    private var began = false

    fun own(down: Boolean, repeat: Int): Boolean {
        if (down && repeat == 0) began = true
        return began
    }
}
