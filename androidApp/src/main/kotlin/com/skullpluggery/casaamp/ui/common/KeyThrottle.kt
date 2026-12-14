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

private val confirmKeys = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter)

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
