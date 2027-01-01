package com.skullpluggery.casaamp.playback

import androidx.annotation.OptIn
import androidx.media3.common.DeviceInfo
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.skullpluggery.casaamp.core.playback.VolumeTarget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(UnstableApi::class)
class RemoteVolumeTest {
    private val bedroom = VolumeTarget("bedroom", "Bedroom", followers = 0, grouped = false, level = 35, muted = false, canMute = true)

    private fun remote(target: VolumeTarget? = bedroom, playsHere: Boolean = false, selectedPlaysHere: Boolean = false, inCar: Boolean = false) =
        remoteVolumeOf(target, playsHere, selectedPlaysHere, inCar)

    @Test
    fun theVolumeIsThatOfTheSelectedSpeakerWhereTheMusicIsNotThisDevicesAlone() {
        assertEquals(bedroom, remote())
        assertEquals(bedroom, remote(playsHere = true, selectedPlaysHere = true), "in a group with it")
        assertNull(remote(playsHere = true), "this device plays something else")
        assertNull(remote(target = null), "this device alone is selected")
    }

    @Test
    fun inACarTheVolumeIsNeverASpeakers() = listOf(true, false).forEach { playsHere ->
        assertNull(remote(playsHere = playsHere, selectedPlaysHere = playsHere, inCar = true))
    }

    @Test
    fun theSessionTellsWhereTheVolumeIs() {
        val before = SimpleBasePlayer.State.Builder().build()
        val remote = before.withVolumeOf(bedroom)
        assertEquals(DeviceInfo.PLAYBACK_TYPE_REMOTE, remote.deviceInfo.playbackType)
        assertEquals(listOf(0, 35, 100), listOf(remote.deviceInfo.minVolume, remote.deviceVolume, remote.deviceInfo.maxVolume))
        assertFalse(remote.isDeviceMuted)
        assertTrue(before.withVolumeOf(bedroom.copy(muted = true)).isDeviceMuted)
        assertEquals(DeviceInfo.PLAYBACK_TYPE_LOCAL, before.withVolumeOf(null).deviceInfo.playbackType)
        assertEquals(DeviceInfo.PLAYBACK_TYPE_REMOTE, before.withVolumeOf(null, isOther = true).deviceInfo.playbackType, "elsewhere, without a volume")
    }
}
