package com.skullpluggery.casaamp.playback

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import com.skullpluggery.casaamp.core.audio.MixerFormat

private const val AUDIO_STREAMING = 2

private val log = playbackLog("Mixer")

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

private fun encodingName(encoding: Int): String = when (encoding) {
    AudioFormat.ENCODING_PCM_FLOAT -> "float"
    else -> depthOfPcm(encoding)?.let { "$it bit" } ?: "encoding $encoding"
}

/* A mixer as Android lists it, usable here or not. */
internal data class ListedMixer(val behavior: Int, val channelMask: Int, val encoding: Int, val sampleRate: Int)

/* For a report: "16 bit, stereo: 44100 48000; float, stereo, bit-perfect: 96000". */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
internal fun listingOf(mixers: List<ListedMixer>): String = mixers.groupBy { it.copy(sampleRate = 0) }.entries
    .joinToString("; ") { (kind, atRates) ->
        val encoding = encodingName(kind.encoding)
        val channels = if (kind.channelMask == AudioFormat.CHANNEL_OUT_STEREO) "stereo" else "channels ${kind.channelMask}"
        val bitPerfect = ", bit-perfect".takeIf { kind.behavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }.orEmpty()
        "$encoding, $channels$bitPerfect: ${atRates.map { it.sampleRate }.distinct().sorted().joinToString(" ")}"
    }
    .ifEmpty { "nothing" }

/* For a report. Android can take the one list from the other, so that they agree proves nothing; that they differ does. */
internal fun ratesOf(profiles: List<Pair<Int, List<Int>>>): String = profiles.groupBy({ encodingName(it.first) }) { it.second }.entries
    .joinToString("; ") { (encoding, rates) -> "$encoding: ${rates.flatten().distinct().sorted().joinToString(" ").ifEmpty { "any rate" }}" }
    .ifEmpty { "nothing" }

/* One way a USB device can take sound: the protocol of its interface the most bytes of a packet, and how often one goes as the device declares it. */
internal data class UsbOutput(val protocol: Int, val packetBytes: Int, val interval: Int)

/*
 * The protocol tells the audio class. 192 kHz at 24 bits is 1152 bytes a millisecond. Interval 1 is a packet each
 * millisecond at full speed and eight at high speed, and every step up halves that.
 */
internal fun usbWordsOf(outputs: List<UsbOutput>): String {
    val audioClass = when (val protocol = outputs.firstOrNull()?.protocol ?: return "USB description not shown") {
        0x00 -> "1"
        0x20 -> "2"
        0x30 -> "3"
        else -> "not known, protocol $protocol"
    }
    return "USB audio class $audioClass, packets of up to ${outputs.map { it.packetBytes }.distinct().sorted().joinToString(" ")} bytes at interval ${outputs.map { it.interval }.distinct().sorted().joinToString(" ")}"
}

@ChecksSdkIntAtLeast(api = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
internal fun canSetMixer(sdkInt: Int): Boolean = sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

@ChecksSdkIntAtLeast(api = Build.VERSION_CODES.UPSIDE_DOWN_CAKE, lambda = 1)
internal fun controlFrom(sdkInt: Int, create: () -> MixerControl): MixerControl? =
    if (canSetMixer(sdkInt)) create() else null

fun mixerControl(context: Context): MixerControl? = controlFrom(Build.VERSION.SDK_INT) {
    context.applicationContext.run { AndroidMixerControl(getSystemService(AudioManager::class.java), getSystemService(UsbManager::class.java)) }
}

@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private class AndroidMixerControl(private val audioManager: AudioManager, private val usbManager: UsbManager?) : MixerControl {
    override fun dac(): UsbDac? = audioManager.mediaDevice()?.takeIf { isUsbDac(it.type) }
        ?.let { device ->
            val mixers = audioManager.getSupportedMixerAttributes(device)
            UsbDac(device.id, mixers.mapNotNull(::formatOf).distinct(), listingOf(mixers.map(::listed)), itselfOf(device))
        }

    private fun itselfOf(device: AudioDeviceInfo): String =
        "${ratesOf(device.audioProfiles.map { it.format to it.sampleRates.toList() })}; ${usbWordsOf(usbOutputs())}"

    /* Android shows this much of a USB device without being asked for access to it. */
    private fun usbOutputs(): List<UsbOutput> = runCatching {
        usbManager?.deviceList?.values.orEmpty().map(::outputsOf).firstOrNull { it.isNotEmpty() }
    }.getOrNull().orEmpty()

    private fun outputsOf(device: UsbDevice): List<UsbOutput> = (0 until device.interfaceCount).map(device::getInterface)
        .filter { it.interfaceClass == UsbConstants.USB_CLASS_AUDIO && it.interfaceSubclass == AUDIO_STREAMING }
        .flatMap { setting ->
            (0 until setting.endpointCount).map(setting::getEndpoint)
                .filter { it.direction == UsbConstants.USB_DIR_OUT && it.type == UsbConstants.USB_ENDPOINT_XFER_ISOC }
                .map { UsbOutput(setting.interfaceProtocol, it.maxPacketSize, it.interval) }
        }

    override fun mediaRoute(): String = audioManager.getAudioDevicesForAttributes(mediaAttributes)
        .joinToString(" and ") { routeOf(it.type)?.name ?: "type ${it.type}" }

    override fun isQuiet(): Boolean = !audioManager.isMusicActive

    override fun isSet(dacId: Int): Boolean =
        device(dacId)?.let { audioManager.getPreferredMixerAttributes(mediaAttributes, it) } != null

    override fun set(dacId: Int, format: MixerFormat): Boolean {
        val device = device(dacId) ?: return failed("the DAC is gone")
        val mixer = audioManager.getSupportedMixerAttributes(device).firstOrNull { formatOf(it) == format } ?: return failed("the format is no longer listed")
        if (!audioManager.setPreferredMixerAttributes(mediaAttributes, device, mixer)) return failed("Android said no")
        val kept = audioManager.getPreferredMixerAttributes(mediaAttributes, device)
        return kept == mixer || failed("Android keeps ${kept?.let { listingOf(listOf(listed(it))) } ?: "nothing"}")
    }

    private fun failed(why: String): Boolean {
        log.w { "not set: $why" }
        return false
    }

    /* Android keeps the app with each setting, clears it for that app alone, and keeps it when the app's process ends. */
    override fun clear(dacId: Int) {
        device(dacId)?.let { audioManager.clearPreferredMixerAttributes(mediaAttributes, it) }
    }

    private fun device(id: Int): AudioDeviceInfo? = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.id == id }

    private fun formatOf(mixer: AudioMixerAttributes): MixerFormat? =
        listed(mixer).run { mixerFormatOf(behavior, channelMask, encoding, sampleRate) }

    private fun listed(mixer: AudioMixerAttributes) =
        mixer.format.let { ListedMixer(mixer.mixerBehavior, it.channelMask, it.encoding, it.sampleRate) }
}
