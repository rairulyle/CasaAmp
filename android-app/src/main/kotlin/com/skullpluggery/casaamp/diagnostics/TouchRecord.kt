package com.skullpluggery.casaamp.diagnostics

import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal val touchesRecordedFor = 10.minutes

/** A finger that came down and went up again, in dp. `where` is a part of the screen and `taken` whether anything answered. */
data class Touch(val where: String, val x: Float, val y: Float, val toX: Float, val toY: Float, val dragged: Boolean, val taken: Boolean)

/** Writes the user's touches into the log while they ask for it, never what is there. It ends by itself and with the report. */
class TouchRecord(private val scope: CoroutineScope, private val log: (String) -> Unit) {
    private val _on = MutableStateFlow(false)
    val on: StateFlow<Boolean> = _on.asStateFlow()
    private var ends: Job? = null

    fun set(on: Boolean) {
        if (on == _on.value) return
        ends?.cancel()
        _on.value = on
        log(if (on) "recording touches" else "no longer recording touches")
        if (on) ends = scope.launch {
            delay(touchesRecordedFor)
            set(false)
        }
    }

    fun touched(touch: Touch) {
        if (_on.value) log(lineOf(touch))
    }
}

internal fun lineOf(touch: Touch): String = touch.run {
    val way = if (dragged) "drag from ${x.roundToInt()}, ${y.roundToInt()} to ${toX.roundToInt()}, ${toY.roundToInt()}" else "tap at ${x.roundToInt()}, ${y.roundToInt()}"
    "$way, on $where, ${if (taken) "taken" else "nothing took it"}"
}
