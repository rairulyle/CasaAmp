package com.skullpluggery.casaamp.core.prefs

import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class Preferences(private val settings: Settings) {
    private inner class Flag(private val key: String, default: Boolean) {
        private val state = MutableStateFlow(settings.getBoolean(key, default))
        val value: StateFlow<Boolean> = state.asStateFlow()

        fun set(on: Boolean) {
            settings.putBoolean(key, on)
            state.value = on
        }
    }

    private val vinyl = Flag("vinyl_mode", default = false)
    private val lyrics = Flag("show_lyrics", default = true)
    private val effects = Flag("reduce_effects", default = false)
    private val hiRes = Flag("hi_res_audio", default = true)

    val vinylMode: StateFlow<Boolean> = vinyl.value
    val showLyrics: StateFlow<Boolean> = lyrics.value
    val reduceEffects: StateFlow<Boolean> = effects.value
    val hiResAudio: StateFlow<Boolean> = hiRes.value

    fun setVinylMode(on: Boolean) = vinyl.set(on)
    fun setShowLyrics(on: Boolean) = lyrics.set(on)
    fun setReduceEffects(on: Boolean) = effects.set(on)
    fun setHiResAudio(on: Boolean) = hiRes.set(on)
}
