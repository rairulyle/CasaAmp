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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlin.time.Duration.Companion.milliseconds

private const val PCM_16 = 16
private val ROUTE_SETTLE = 500.milliseconds

private val log = playbackLog("Output")

private val deeperPcm = setOf(AudioFormat.ENCODING_PCM_24BIT_PACKED, AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT)

/* An output that lists no encoding takes any, so only a list with 16-bit PCM and nothing deeper is 16-bit. */
internal fun outputFormatOf(mixerRate: String?, routedEncodings: IntArray?): OutputFormat? {
    val rate = mixerRate?.toIntOrNull()?.takeIf { it > 0 } ?: return null
    if (routedEncodings == null) return OutputFormat(rate, bitDepth = null, fromDevice = false)
    val only16Bit = AudioFormat.ENCODING_PCM_16BIT in routedEncodings && routedEncodings.none { it in deeperPcm }
    return OutputFormat(rate, bitDepth = if (only16Bit) PCM_16 else null, fromDevice = true)
}

/* A plug or unplug arrives as a burst of device callbacks; reading once they settle reconnects the
   speaker once instead of once per callback, and reads the mixer's rate after the switch. */
@OptIn(FlowPreview::class)
class OutputDetector(private val read: () -> OutputFormat?, scope: CoroutineScope) {
    private val routeChanges = MutableSharedFlow<Unit>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    val output: StateFlow<OutputFormat?> = routeChanges
        .debounce(ROUTE_SETTLE)
        .map { read() }
        .stateIn(scope, SharingStarted.Eagerly, read().also { log.i { describe(it) } })

    init {
        output.drop(1).onEach { log.i { describe(it) } }.launchIn(scope)
    }

    fun routeChanged() {
        routeChanges.tryEmit(Unit)
    }

    private fun describe(output: OutputFormat?): String =
        "output ${output?.sampleRate ?: "unknown"} Hz, ${output?.bitDepth ?: "unknown"} bit, fromDevice=${output?.fromDevice}"
}

/* The mixer's rate is what Android's mixer sends to the primary output. Which device media goes to is
   only public from API 33; below it the depth stays unknown, so nothing is reduced on a guess. */
fun outputDetector(context: Context, scope: CoroutineScope): OutputDetector {
    val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val media = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    val routed = {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            null
        } else {
            audioManager.getAudioDevicesForAttributes(media).singleOrNull()?.encodings
        }
    }
    val detector = OutputDetector(read = { outputFormatOf(audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE), routed()) }, scope = scope)
    audioManager.registerAudioDeviceCallback(
        object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = detector.routeChanged()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = detector.routeChanged()
        },
        Handler(Looper.getMainLooper()),
    )
    return detector
}
