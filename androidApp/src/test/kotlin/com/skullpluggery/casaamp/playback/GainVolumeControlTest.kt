package com.skullpluggery.casaamp.playback

import com.russhwolf.settings.MapSettings
import io.music_assistant.sendspin.api.VolumeLevel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class GainVolumeControlTest {
    private val settings = MapSettings()

    @Test
    fun defaultsToFullVolumeUnmuted() = runTest {
        val control = GainVolumeControl(settings)
        assertEquals(VolumeLevel(100, false), control.levels().first())
        assertEquals(1f, control.gain.value)
    }

    @Test
    fun levelsEmitsCurrentThenChanges() = runTest(UnconfinedTestDispatcher()) {
        val control = GainVolumeControl(settings)
        control.setVolume(70)
        val seen = mutableListOf<VolumeLevel>()
        val job = launch { control.levels().take(3).toList(seen) }
        control.setVolume(40)
        control.setMuted(true)
        job.join()
        assertEquals(listOf(VolumeLevel(70, false), VolumeLevel(40, false), VolumeLevel(40, true)), seen)
    }

    @Test
    fun setVolumeKeepsMute() = runTest {
        val control = GainVolumeControl(settings)
        control.setMuted(true)
        control.setVolume(30)
        assertEquals(VolumeLevel(30, true), control.levels().first())
    }

    @Test
    fun valuesAreStoredAndRestored() = runTest {
        GainVolumeControl(settings).apply {
            setVolume(150)
            setMuted(true)
        }
        assertEquals(100, settings.getInt("speaker_volume", -1))
        assertEquals(true, settings.getBoolean("speaker_muted", false))
        settings.putInt("speaker_volume", 25)
        assertEquals(VolumeLevel(25, true), GainVolumeControl(settings).levels().first())
    }

    @Test
    fun gainFollowsLevelAndMute() {
        val control = GainVolumeControl(settings)
        control.setVolume(50)
        assertEquals(0.25f, control.gain.value)
        control.setMuted(true)
        assertEquals(0f, control.gain.value)
        control.setMuted(false)
        assertEquals(0.25f, control.gain.value)
    }
}
