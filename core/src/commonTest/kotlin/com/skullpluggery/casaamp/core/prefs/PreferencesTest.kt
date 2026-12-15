package com.skullpluggery.casaamp.core.prefs

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals

class PreferencesTest {
    private val settings = MapSettings()

    private fun Preferences.values() = listOf(vinylMode.value, showLyrics.value, reduceEffects.value, hiResAudio.value)

    @Test fun defaults() = assertEquals(listOf(false, true, false, true), Preferences(settings).values())

    @Test fun setAndReadBack() {
        val preferences = Preferences(settings)
        preferences.setVinylMode(true)
        preferences.setShowLyrics(false)
        preferences.setReduceEffects(true)
        preferences.setHiResAudio(false)
        assertEquals(listOf(true, false, true, false), preferences.values())
        assertEquals(
            mapOf("vinyl_mode" to true, "show_lyrics" to false, "reduce_effects" to true, "hi_res_audio" to false),
            settings.keys.associateWith { settings.getBoolean(it, false) },
        )
    }

    @Test fun survivesANewInstance() {
        Preferences(settings).apply {
            setVinylMode(true)
            setShowLyrics(false)
        }
        assertEquals(listOf(true, false, false, true), Preferences(settings).values())
    }
}
