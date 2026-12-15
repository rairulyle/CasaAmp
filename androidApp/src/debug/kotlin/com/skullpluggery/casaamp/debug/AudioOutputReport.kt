package com.skullpluggery.casaamp.debug

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.util.Log

internal const val PROBE_TAG = "CasaAmp.AudioProbe"

internal fun probeLog(line: String) {
    Log.i(PROBE_TAG, line)
}

internal val mediaAttributes: AudioAttributes
    get() = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

internal fun pcmFormat(encoding: Int, sampleRate: Int, channelMask: Int): AudioFormat = AudioFormat.Builder()
    .setEncoding(encoding)
    .setSampleRate(sampleRate)
    .setChannelMask(channelMask)
    .build()

internal fun reportAudioOutputs(audioManager: AudioManager) {
    val sdk = Build.VERSION.SDK_INT
    probeLog("REPORT sdk=$sdk")
    probeLog("REPORT outputSampleRate=${audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)}")
    probeLog("REPORT outputFramesPerBuffer=${audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)}")
    audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).forEach { reportDevice(audioManager, it) }
    if (sdk >= Build.VERSION_CODES.TIRAMISU) reportDirectProfiles(audioManager)
    reportSupportMatrix()
    probeLog("REPORT done")
}

private fun reportDevice(audioManager: AudioManager, device: AudioDeviceInfo) {
    val id = "REPORT device id=${device.id} type=${deviceTypeName(device.type)}"
    probeLog("$id product=${device.productName}")
    probeLog("$id sampleRates=${device.sampleRates.contentToString()}")
    probeLog("$id encodings=${device.encodings.joinNames(::encodingName)}")
    probeLog("$id channelMasks=${device.channelMasks.joinNames(::channelMaskName)}")
    probeLog("$id channelCounts=${device.channelCounts.contentToString()}")
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        probeLog("$id encapsulationModes=${device.encapsulationModes.contentToString()}")
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        device.audioProfiles.forEach { profile ->
            probeLog(
                "$id profile format=${encodingName(profile.format)} " +
                    "sampleRates=${profile.sampleRates.contentToString()} " +
                    "channelMasks=${profile.channelMasks.joinNames(::channelMaskName)} " +
                    "encapsulationType=${profile.encapsulationType}",
            )
        }
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val mixers = audioManager.getSupportedMixerAttributes(device)
        if (mixers.isEmpty()) probeLog("$id mixerAttributes none")
        mixers.forEach { mixer ->
            val format = mixer.format
            probeLog(
                "$id mixerAttributes encoding=${encodingName(format.encoding)} sampleRate=${format.sampleRate} " +
                    "channelMask=${channelMaskName(format.channelMask)} behavior=${mixerBehaviorName(mixer.mixerBehavior)}",
            )
        }
    }
}

private fun reportDirectProfiles(audioManager: AudioManager) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val profiles = audioManager.getDirectProfilesForAttributes(mediaAttributes)
    if (profiles.isEmpty()) probeLog("REPORT directProfile none")
    profiles.forEach { profile ->
        probeLog(
            "REPORT directProfile format=${encodingName(profile.format)} " +
                "sampleRates=${profile.sampleRates.contentToString()} " +
                "channelMasks=${profile.channelMasks.joinNames(::channelMaskName)}",
        )
    }
}

private fun reportSupportMatrix() {
    val sdk = Build.VERSION.SDK_INT
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
        probeLog("REPORT matrix needs API 29")
        return
    }
    var unsupported = 0
    matrixEncodings.filter { sdk >= it.minSdk }.forEach { (encoding) ->
        matrixSampleRates.forEach { rate ->
            ProbeLayout.entries.forEach { layout ->
                val row = "REPORT matrix ${encodingName(encoding)} $rate ${layout.label}"
                runCatching {
                    val format = pcmFormat(encoding, rate, layout.channelMask)
                    val direct = directSupport(format)
                    val offload = AudioManager.isOffloadedPlaybackSupported(format, mediaAttributes)
                    if (direct.supported || offload) {
                        val minBuffer = AudioTrack.getMinBufferSize(rate, layout.channelMask, encoding)
                        probeLog("$row direct=${direct.name} offload=$offload minBufferSize=$minBuffer")
                    } else {
                        unsupported++
                    }
                }.onFailure { probeLog("$row error ${it.javaClass.simpleName}: ${it.message}") }
            }
        }
    }
    probeLog("REPORT matrix unsupported=$unsupported")
}

private class DirectSupport(val supported: Boolean, val name: String)

private fun directSupport(format: AudioFormat): DirectSupport =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val flags = AudioManager.getDirectPlaybackSupport(format, mediaAttributes)
        DirectSupport(flags != AudioManager.DIRECT_PLAYBACK_NOT_SUPPORTED, directSupportName(flags))
    } else {
        legacyDirectSupport(format).let { DirectSupport(it, it.toString()) }
    }

@Suppress("DEPRECATION")
private fun legacyDirectSupport(format: AudioFormat): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && AudioTrack.isDirectPlaybackSupported(format, mediaAttributes)
