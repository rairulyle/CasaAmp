package com.skullpluggery.casaamp.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.skullpluggery.casaamp.core.audio.OutputFormat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val PCM_16 = 16

private val log = playbackLog("Output")

private val deeperPcm = setOf(AudioFormat.ENCODING_PCM_24BIT_PACKED, AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT)

/* An output that lists no encoding takes any, so only a list with 16-bit PCM and nothing deeper is 16-bit. */
internal fun outputFormatOf(mixerRate: String?, routedEncodings: IntArray?): OutputFormat? {
    val rate = mixerRate?.toIntOrNull()?.takeIf { it > 0 } ?: return null
    if (routedEncodings == null) return OutputFormat(rate, bitDepth = null, fromDevice = false)
    val only16Bit = AudioFormat.ENCODING_PCM_16BIT in routedEncodings && routedEncodings.none { it in deeperPcm }
    return OutputFormat(rate, bitDepth = if (only16Bit) PCM_16 else null, fromDevice = true)
}

/* The mixer's rate is what Android's mixer sends to the primary output. Which device media goes to is
   only public from API 33; below it the depth stays unknown, so nothing is reduced on a guess. */
class OutputDetector(context: Context) {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mediaAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    private val _output = MutableStateFlow(read())
    val output: StateFlow<OutputFormat?> = _output.asStateFlow()

    init {
        log.i { describe(_output.value) }
        audioManager.registerAudioDeviceCallback(
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = refresh()
                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = refresh()
            },
            Handler(Looper.getMainLooper()),
        )
    }

    private fun refresh() {
        val next = read()
        if (next != _output.value) log.i { describe(next) }
        _output.value = next
    }

    private fun describe(output: OutputFormat?): String =
        "output ${output?.sampleRate ?: "unknown"} Hz, ${output?.bitDepth ?: "unknown"} bit, fromDevice=${output?.fromDevice}"

    private fun read(): OutputFormat? = outputFormatOf(audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE), routedEncodings())

    private fun routedEncodings(): IntArray? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return audioManager.getAudioDevicesForAttributes(mediaAttributes).singleOrNull()?.encodings
    }
}
