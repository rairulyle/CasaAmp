package com.skullpluggery.casaamp.playback

import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.playback.VolumeTarget
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val DRAG_SETTLED_MS = 150L

/* The system's sliders tell of every level on their way, and a group, which moves by whole steps, would sway along. */
class VolumeDrag(private val speaker: SelectedSpeaker, private val target: StateFlow<VolumeTarget?>) {
    private val moving = Mutex()
    private var asked = 0

    suspend fun to(level: Int) {
        val ask = ++asked
        delay(DRAG_SETTLED_MS)
        moving.withLock {
            val moved = target.value.takeIf { ask == asked } ?: return
            speaker.moveVolume(moved, level - moved.level)
        }
    }
}
