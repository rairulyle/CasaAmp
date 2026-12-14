package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

private val hideAfter = 5.seconds

@Stable
class ControlsVisibility(
    private val scope: CoroutineScope,
    initiallyVisible: Boolean = false,
) {
    var visible by mutableStateOf(initiallyVisible)
        private set
    private var timer: Job? = null

    fun poke() {
        visible = true
        timer?.cancel()
        timer = scope.launch {
            delay(hideAfter)
            visible = false
        }
    }

    fun hide() {
        timer?.cancel()
        visible = false
    }
}

@Composable
fun rememberControlsVisibility(initiallyVisible: Boolean = false): ControlsVisibility {
    val scope = rememberCoroutineScope()
    return remember { ControlsVisibility(scope, initiallyVisible) }
}
