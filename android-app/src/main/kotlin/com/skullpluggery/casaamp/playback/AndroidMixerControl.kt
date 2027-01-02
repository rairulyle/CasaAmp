package com.skullpluggery.casaamp.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.media.AudioTrack
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import com.skullpluggery.casaamp.core.audio.MixerFormat

internal fun isUsbDac(type: Int): Boolean = type == AudioDeviceInfo.TYPE_USB_DEVICE || type == AudioDeviceInfo.TYPE_USB_HEADSET

/* The same as the audio module's track has: Android matches the two. */
internal val mediaAttributes: AudioAttributes by lazy {
    AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun AudioManager.mediaDevice(): AudioDeviceInfo? = getAudioDevicesForAttributes(mediaAttributes).singleOrNull()

internal fun depthOfPcm(encoding: Int): Int? = when (encoding) {
    AudioFormat.ENCODING_PCM_16BIT -> 16
    AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
    AudioFormat.ENCODING_PCM_32BIT -> 32
    else -> null
}

/*
 * Only MIXER_BEHAVIOR_DEFAULT is used. With MIXER_BEHAVIOR_BIT_PERFECT Android applies no volume of its own and leaves it to
 * the DAC's own control, which it raises to the full, or to nothing where a DAC has none.
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
internal fun mixerFormatOf(behavior: Int, channelMask: Int, encoding: Int, sampleRate: Int): MixerFormat? =
    if (behavior == AudioMixerAttributes.MIXER_BEHAVIOR_DEFAULT && channelMask == AudioFormat.CHANNEL_OUT_STEREO) {
        depthOfPcm(encoding)?.let { MixerFormat(sampleRate, it) }
    } else {
        null
    }

@ChecksSdkIntAtLeast(api = Build.VERSION_CODES.UPSIDE_DOWN_CAKE, lambda = 1)
internal fun controlFrom(sdkInt: Int, create: () -> MixerControl): MixerControl? =
    if (sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) create() else null

fun mixerControl(context: Context): MixerControl? = controlFrom(Build.VERSION.SDK_INT) {
    AndroidMixerControl(context.applicationContext.getSystemService(AudioManager::class.java))
}

@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private class AndroidMixerControl(private val audioManager: AudioManager) : MixerControl {
    override fun dac(): UsbDac? = audioManager.mediaDevice()?.takeIf { isUsbDac(it.type) }
        ?.let { device -> UsbDac(device.id, audioManager.getSupportedMixerAttributes(device).mapNotNull(::formatOf).distinct()) }

    override fun isQuiet(): Boolean = !audioManager.isMusicActive

    override fun isSet(dacId: Int): Boolean =
        device(dacId)?.let { audioManager.getPreferredMixerAttributes(mediaAttributes, it) } != null

    override fun set(dacId: Int, format: MixerFormat): Boolean {
        val device = device(dacId) ?: return false
        val mixer = audioManager.getSupportedMixerAttributes(device).firstOrNull { formatOf(it) == format } ?: return false
        return audioManager.setPreferredMixerAttributes(mediaAttributes, device, mixer) &&
            audioManager.getPreferredMixerAttributes(mediaAttributes, device) == mixer
    }

    /* Android keeps the app with each setting, clears it for that app alone, and keeps it when the app's process ends. */
    override fun clear(dacId: Int) {
        device(dacId)?.let { audioManager.clearPreferredMixerAttributes(mediaAttributes, it) }
    }

    /* Android asks the mixer that the media stream goes to now, unlike PROPERTY_OUTPUT_SAMPLE_RATE, the primary one's. */
    override fun actualRate(): Int? = AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC).takeIf { it > 0 }

    private fun device(id: Int): AudioDeviceInfo? = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.id == id }

    private fun formatOf(mixer: AudioMixerAttributes): MixerFormat? =
        mixer.format.let { mixerFormatOf(mixer.mixerBehavior, it.channelMask, it.encoding, it.sampleRate) }
}
