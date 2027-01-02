package com.skullpluggery.casaamp.playback

import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioMixerAttributes
import com.skullpluggery.casaamp.core.audio.MixerFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private object NoControl : MixerControl {
    override fun dac(): UsbDac? = null
    override fun mediaRoute() = ""
    override fun isQuiet() = false
    override fun isSet(dacId: Int) = false
    override fun set(dacId: Int, format: MixerFormat) = false
    override fun clear(dacId: Int) = Unit
}

class AndroidMixerControlTest {
    private fun formatOf(
        behavior: Int = AudioMixerAttributes.MIXER_BEHAVIOR_DEFAULT,
        channels: Int = AudioFormat.CHANNEL_OUT_STEREO,
        encoding: Int = AudioFormat.ENCODING_PCM_24BIT_PACKED,
    ) = mixerFormatOf(behavior, channels, encoding, 192_000)

    @Test
    fun belowAndroid14NothingIsEvenCreated() {
        listOf(28, 33).forEach { assertNull(controlFrom(it) { error("created on $it") }) }
        listOf(34, 37).forEach { assertNotNull(controlFrom(it) { NoControl }) }
    }

    @Test
    fun aBitPerfectMixerIsNeverUsed() {
        assertEquals(MixerFormat(192_000, 24), formatOf())
        assertNull(formatOf(behavior = AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT))
    }

    @Test
    fun onlyStereoPcmIsUsed() {
        listOf(AudioFormat.CHANNEL_OUT_MONO, AudioFormat.CHANNEL_OUT_5POINT1, AudioFormat.CHANNEL_INVALID).forEach { assertNull(formatOf(channels = it)) }
        listOf(AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_AC3).forEach { assertNull(formatOf(encoding = it)) }
    }

    @Test
    fun onlyAUsbDacIsFollowed() {
        val types = listOf(
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY,
            AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        )
        assertEquals(listOf(AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET), types.filter(::isUsbDac))
    }

    @Test
    fun theListingNamesEveryRateAndEncodingAlsoThoseThatAreNotUsed() {
        fun listed(encoding: Int, rate: Int, behavior: Int = AudioMixerAttributes.MIXER_BEHAVIOR_DEFAULT, channels: Int = AudioFormat.CHANNEL_OUT_STEREO) =
            ListedMixer(behavior, channels, encoding, rate)
        val mixers = listOf(
            listed(AudioFormat.ENCODING_PCM_16BIT, 48_000),
            listed(AudioFormat.ENCODING_PCM_FLOAT, 48_000),
            listed(AudioFormat.ENCODING_PCM_16BIT, 44_100),
            listed(AudioFormat.ENCODING_PCM_32BIT, 96_000, AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT),
            listed(AudioFormat.ENCODING_AC3, 48_000, channels = AudioFormat.CHANNEL_OUT_MONO),
        )
        assertEquals("16 bit, stereo: 44100 48000; float, stereo: 48000; 32 bit, stereo, bit-perfect: 96000; encoding 5, channels 4: 48000", listingOf(mixers))
        assertEquals("nothing", listingOf(emptyList()))
    }

    @Test
    fun whatTheDacListsForItselfAndItsUsbClassAreTold() {
        val profiles = listOf(AudioFormat.ENCODING_PCM_24BIT_PACKED to listOf(96_000, 48_000), AudioFormat.ENCODING_PCM_16BIT to listOf(192_000), AudioFormat.ENCODING_PCM_FLOAT to emptyList())
        assertEquals("24 bit: 48000 96000; 16 bit: 192000; float: any rate", ratesOf(profiles))
        assertEquals("nothing", ratesOf(emptyList()))
        assertEquals("USB audio class 1, packets of up to 388 582 bytes at interval 1", usbWordsOf(listOf(UsbOutput(0, 582, 1), UsbOutput(0, 388, 1), UsbOutput(0, 582, 1))))
        assertEquals("USB audio class 2, packets of up to 776 bytes at interval 1 2", usbWordsOf(listOf(UsbOutput(0x20, 776, 2), UsbOutput(0x20, 776, 1))))
        assertEquals("USB description not shown", usbWordsOf(emptyList()))
    }
}
