package com.skullpluggery.casaamp.playback

import android.media.AudioManager
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OwnVolumeTest {
    private val volume = "android.media.VOLUME_CHANGED_ACTION"
    private val mute = "android.media.STREAM_MUTE_CHANGED_ACTION"

    @Test
    fun onlyAChangeOfTheMusicCounts() {
        assertTrue(isChangeOfMusic(volume, AudioManager.STREAM_MUSIC, level = 6, before = 5))
        assertTrue(isChangeOfMusic(mute, AudioManager.STREAM_MUSIC, level = -1, before = -1))
        assertFalse(isChangeOfMusic(volume, AudioManager.STREAM_MUSIC, level = 5, before = 5), "another output")
        assertFalse(isChangeOfMusic(volume, AudioManager.STREAM_ALARM, level = 6, before = 5))
        assertFalse(isChangeOfMusic(mute, AudioManager.STREAM_ALARM, level = -1, before = -1))
    }
}
