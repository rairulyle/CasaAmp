package com.skullpluggery.casaamp.core.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** For a device that keeps its volume keys to itself: whom to tell that they do not change `target`. Once for each speaker as
 *  long as the app runs, since the device's own volume may be what was meant. For one thread. */
class VolumeHint(private val target: StateFlow<VolumeTarget?>, scope: CoroutineScope) {
    private val told = mutableSetOf<String>()
    private val tells = MutableStateFlow<String?>(null)

    val shown: StateFlow<VolumeTarget?> = combine(target, tells) { target, tells -> target?.takeIf { it.playerId == tells } }
        .stateIn(scope, SharingStarted.Eagerly, null)

    fun ownVolumeChanged() {
        val speaker = target.value?.playerId ?: return
        if (told.add(speaker)) tells.value = speaker
    }

    fun done() {
        tells.value = null
    }
}
