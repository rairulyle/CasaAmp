package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skullpluggery.casaamp.core.diagnostics.textOf
import com.skullpluggery.casaamp.diagnostics.Touch
import com.skullpluggery.casaamp.diagnostics.TouchRecord

/* Null where nothing is recorded, as in a preview. */
internal val LocalTouchRecord = staticCompositionLocalOf<TouchRecord?> { null }

/* Around a whole window. It listens last and takes nothing, so that it sees what the rest took and changes none of it. */
@Composable
internal fun Modifier.recordsTouches(where: (Offset) -> String): Modifier {
    val record = LocalTouchRecord.current ?: return this
    val on by record.on.collectAsStateWithLifecycle()
    if (!on) return this
    return pointerInput(record) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            val place = where(down.position)
            var taken = down.isConsumed
            var dragged = false
            var last = down
            while (last.pressed) {
                last = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id } ?: break
                taken = taken || last.isConsumed
                dragged = dragged || (last.position - down.position).getDistance() > viewConfiguration.touchSlop
            }
            record.touched(Touch(place, down.position.x / density, down.position.y / density, last.position.x / density, last.position.y / density, dragged, taken))
        }
    }
}

/* By where things are laid out: what should have had it. Now playing between its places lies over some of that. */
internal fun FrameState.partAt(place: Offset): String {
    val player = playerSheet?.layer
    if (player != null && player.atRestOpen) return "now playing"
    val part = if (bar?.takeIf { it.isAttached }?.boundsInRoot()?.contains(place) == true) "the bar" else "the page"
    return if (player == null || player.closed) part else "$part with now playing ${textOf(player)}"
}
