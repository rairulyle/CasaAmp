package com.skullpluggery.casaamp.playback

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.skullpluggery.casaamp.core.audio.OutputDevice
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.OutputRoute
import com.skullpluggery.casaamp.core.audio.RunningMixer
import com.skullpluggery.casaamp.core.audio.runningAt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

private const val PCM_16 = 16
private const val PCM_24 = 24
private const val PCM_32 = 32
private val ROUTE_SETTLE = 500.milliseconds

private val log = playbackLog("Output")

private val deeperPcm = setOf(AudioFormat.ENCODING_PCM_24BIT_PACKED, AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT)

/*
 * What is connected by HDMI or USB lists its own formats when it is plugged in. For every other output the list is
 * written into the system's audio policy, or left out, and does not say what the mixer sends there: a Pixel 4 lists
 * 16-bit PCM alone for Bluetooth and mixes music for its speaker at 24 bits. No public API tells the real depth.
 */
private val selfDescribing = setOf(OutputRoute.HDMI, OutputRoute.HDMI_ARC, OutputRoute.HDMI_EARC, OutputRoute.USB)

/* An output that lists no encoding takes any, so only a list with 16-bit PCM and nothing deeper is 16-bit. */
private fun listsOnly16Bit(encodings: IntArray): Boolean = AudioFormat.ENCODING_PCM_16BIT in encodings && encodings.none { it in deeperPcm }

/* `type` and `routedEncodings` are the device's that media goes to, null when the system does not say which. */
internal fun outputFormatOf(mixerRate: String?, type: Int?, routedEncodings: IntArray?): OutputFormat? {
    val rate = mixerRate?.toIntOrNull()?.takeIf { it > 0 } ?: return null
    if (type == null || routedEncodings == null) return OutputFormat(rate, bitDepth = null, fromDevice = false)
    val is16Bit = routeOf(type) in selfDescribing && listsOnly16Bit(routedEncodings)
    return OutputFormat(rate, bitDepth = if (is16Bit) PCM_16 else null, fromDevice = true)
}

/* An empty list means the device does not say. A device with no name of its own is given this one's model. */
internal fun outputDeviceOf(name: CharSequence?, type: Int, sampleRates: IntArray, encodings: IntArray, model: String): OutputDevice = OutputDevice(
    name = name?.toString()?.trim()?.takeUnless { it.isEmpty() || it == model },
    route = routeOf(type),
    maxSampleRate = sampleRates.maxOrNull(),
    maxBitDepth = when {
        AudioFormat.ENCODING_PCM_32BIT in encodings -> PCM_32
        AudioFormat.ENCODING_PCM_24BIT_PACKED in encodings -> PCM_24
        AudioFormat.ENCODING_PCM_FLOAT in encodings -> null
        routeOf(type) in selfDescribing && listsOnly16Bit(encodings) -> PCM_16
        else -> null
    },
)

internal fun routeOf(type: Int): OutputRoute? = when (type) {
    AudioDeviceInfo.TYPE_HDMI -> OutputRoute.HDMI
    AudioDeviceInfo.TYPE_HDMI_ARC -> OutputRoute.HDMI_ARC
    AudioDeviceInfo.TYPE_HDMI_EARC -> OutputRoute.HDMI_EARC
    AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> OutputRoute.USB
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER -> OutputRoute.BLUETOOTH
    AudioDeviceInfo.TYPE_LINE_DIGITAL -> OutputRoute.DIGITAL
    AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_AUX_LINE -> OutputRoute.ANALOG
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> OutputRoute.HEADPHONES
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> OutputRoute.BUILT_IN
    else -> null
}

/* A plug or unplug arrives as a burst of device callbacks; reading once they settle reconnects the
   speaker once instead of once per callback, and reads the mixer's rate after the switch. */
@OptIn(FlowPreview::class)
class OutputDetector(
    private val read: () -> OutputFormat?,
    scope: CoroutineScope,
    mixer: StateFlow<RunningMixer?> = MutableStateFlow(null),
    offerChanges: Flow<Any?> = emptyFlow(),
) {
    private val routeChanges = MutableSharedFlow<Unit>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** As the system tells of it, whatever the mixer is set to for the track that plays. */
    val routed: StateFlow<OutputFormat?> = routeChanges
        .debounce(ROUTE_SETTLE)
        .map { read() }
        .stateIn(scope, SharingStarted.Eagerly, read().also { log.i { describe(it) } })

    /** As it runs now. */
    val output: StateFlow<OutputFormat?> = combine(routed, mixer) { output, running -> output?.runningAt(running) }
        .stateIn(scope, SharingStarted.Eagerly, routed.value)

    init {
        offerChanges.onEach { routeChanged() }.launchIn(scope)
        output.drop(1).onEach { log.i { describe(it) } }.launchIn(scope)
    }

    fun routeChanged() {
        routeChanges.tryEmit(Unit)
    }

    private fun describe(output: OutputFormat?): String =
        "output ${output?.sampleRate ?: "unknown"} Hz, ${output?.bitDepth ?: "unknown"} bit, fromDevice=${output?.fromDevice}, mixer formats=${output?.mixerFormats?.size ?: 0}"
}

/* The mixer's rate is what Android's mixer sends to the primary output. Which device media goes to is
   only public from API 33; below it the depth stays unknown, so nothing is reduced on a guess. */
fun outputDetector(context: Context, scope: CoroutineScope, mixer: TrackMixer): OutputDetector {
    val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val routed = { if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) null else audioManager.mediaDevice() }
    val read = {
        val device = routed()
        outputFormatOf(audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE), device?.type, device?.encodings)
            ?.copy(
                device = device?.let { outputDeviceOf(it.productName, it.type, it.sampleRates, it.encodings, Build.MODEL) },
                mixerFormats = mixer.offered(),
            )
    }
    val detector = OutputDetector(read, scope, mixer.running, mixer.offerChanges)
    audioManager.registerAudioDeviceCallback(
        object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = detector.routeChanged()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                val ids = removedDevices.orEmpty().map { it.id }
                /* Off the main thread: it waits while a track sets the mixer. */
                scope.launch {
                    mixer.unplugged(ids)
                    detector.routeChanged()
                }
            }
        },
        Handler(Looper.getMainLooper()),
    )
    return detector
}
