package com.skullpluggery.casaamp.playback

import android.media.AudioManager
import com.skullpluggery.casaamp.core.audio.OutputRoute
import com.skullpluggery.casaamp.core.audio.SystemVolume
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OwnVolumeTest {
    private val volume = "android.media.VOLUME_CHANGED_ACTION"
    private val mute = "android.media.STREAM_MUTE_CHANGED_ACTION"

    @Test
    fun theLoudestStepAloneIsFull() {
        assertEquals(SystemVolume(100, muted = false), systemVolumeOf(index = 15, max = 15, muted = false, fixed = false))
        assertEquals(SystemVolume(47, muted = false), systemVolumeOf(index = 7, max = 15, muted = false, fixed = false))
        assertEquals(SystemVolume(99, muted = false), systemVolumeOf(index = 149, max = 150, muted = false, fixed = false))
        assertEquals(SystemVolume(1, muted = false), systemVolumeOf(index = 1, max = 300, muted = false, fixed = false))
        assertEquals(SystemVolume(0, muted = true), systemVolumeOf(index = 0, max = 15, muted = false, fixed = false))
        assertTrue(systemVolumeOf(index = 7, max = 15, muted = true, fixed = false).muted)
        assertEquals(SystemVolume.FULL, systemVolumeOf(index = 7, max = 15, muted = false, fixed = true), "the device leaves it to what is connected")
    }

    @Test
    fun onlyWhereAndroidItselfTurnsTheSamplesDownIsItsLevelTaken() {
        listOf(OutputRoute.USB, OutputRoute.BUILT_IN, OutputRoute.HEADPHONES, null).forEach { assertTrue(turnsDownItself(listOf(it)), "$it") }
        listOf(OutputRoute.HDMI, OutputRoute.HDMI_ARC, OutputRoute.HDMI_EARC, OutputRoute.BLUETOOTH).forEach { assertFalse(turnsDownItself(listOf(OutputRoute.BUILT_IN, it)), "$it") }
    }

    @Test
    fun onlyAChangeOfTheMusicCounts() {
        assertTrue(isChangeOfMusic(volume, AudioManager.STREAM_MUSIC, level = 6, before = 5))
        assertTrue(isChangeOfMusic(mute, AudioManager.STREAM_MUSIC, level = -1, before = -1))
        assertFalse(isChangeOfMusic(volume, AudioManager.STREAM_MUSIC, level = 5, before = 5), "another output")
        assertFalse(isChangeOfMusic(volume, AudioManager.STREAM_ALARM, level = 6, before = 5))
        assertFalse(isChangeOfMusic(mute, AudioManager.STREAM_ALARM, level = -1, before = -1))
    }
}
