@file:Suppress("InlinedApi")

package com.skullpluggery.casaamp.debug

import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes

internal enum class ProbeLayout(val label: String, val channelMask: Int, val channelCount: Int) {
    STEREO("stereo", AudioFormat.CHANNEL_OUT_STEREO, 2),
    SURROUND_5_1("5.1", AudioFormat.CHANNEL_OUT_5POINT1, 6),
    SURROUND_7_1("7.1", AudioFormat.CHANNEL_OUT_7POINT1_SURROUND, 8),
}

internal enum class ProbePath(val label: String) {
    PLAIN("plain"),
    OFFLOAD("offloaded"),
    TUNNEL("tunnelled"),
}

internal data class PlayCandidate(
    val number: Int,
    val path: ProbePath,
    val layout: ProbeLayout,
    val encoding: Int,
    val sampleRate: Int,
    val minSdk: Int = 28,
) {
    val bytesPerSample: Int get() = bytesPerSample(encoding)
    val frameSize: Int get() = bytesPerSample * layout.channelCount
    val label: String get() = "${path.label} ${layout.label} ${bytesPerSample * 8}-bit $sampleRate"
}

internal val playCandidates: List<PlayCandidate> = listOf(
    PlayCandidate(1, ProbePath.PLAIN, ProbeLayout.STEREO, AudioFormat.ENCODING_PCM_16BIT, 44100),
    PlayCandidate(2, ProbePath.PLAIN, ProbeLayout.STEREO, AudioFormat.ENCODING_PCM_16BIT, 96000),
    PlayCandidate(3, ProbePath.OFFLOAD, ProbeLayout.STEREO, AudioFormat.ENCODING_PCM_16BIT, 44100, minSdk = 29),
    PlayCandidate(4, ProbePath.PLAIN, ProbeLayout.SURROUND_5_1, AudioFormat.ENCODING_PCM_16BIT, 44100),
    PlayCandidate(5, ProbePath.PLAIN, ProbeLayout.SURROUND_5_1, AudioFormat.ENCODING_PCM_16BIT, 96000),
    PlayCandidate(6, ProbePath.PLAIN, ProbeLayout.SURROUND_5_1, AudioFormat.ENCODING_PCM_16BIT, 192000),
    PlayCandidate(7, ProbePath.PLAIN, ProbeLayout.SURROUND_7_1, AudioFormat.ENCODING_PCM_16BIT, 96000),
    PlayCandidate(8, ProbePath.TUNNEL, ProbeLayout.STEREO, AudioFormat.ENCODING_PCM_16BIT, 44100),
    PlayCandidate(9, ProbePath.PLAIN, ProbeLayout.STEREO, AudioFormat.ENCODING_PCM_24BIT_PACKED, 96000, minSdk = 31),
    PlayCandidate(10, ProbePath.PLAIN, ProbeLayout.SURROUND_5_1, AudioFormat.ENCODING_PCM_24BIT_PACKED, 96000, minSdk = 31),
)

internal fun candidatesToRun(only: Int): List<PlayCandidate> =
    if (only > 0) playCandidates.filter { it.number == only } else playCandidates

internal fun silenceChunk(candidate: PlayCandidate, millis: Int): ByteArray =
    ByteArray(candidate.sampleRate * millis / 1000 * candidate.frameSize)

internal fun frameTimestampNs(framesWritten: Long, sampleRate: Int): Long = framesWritten * 1_000_000_000L / sampleRate

internal fun bytesPerSample(encoding: Int): Int = when (encoding) {
    AudioFormat.ENCODING_PCM_8BIT -> 1
    AudioFormat.ENCODING_PCM_16BIT -> 2
    AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
    AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 4
    else -> throw IllegalArgumentException("not a PCM encoding: ${encodingName(encoding)}")
}

internal data class MatrixEncoding(val encoding: Int, val minSdk: Int)

internal val matrixEncodings = listOf(
    MatrixEncoding(AudioFormat.ENCODING_PCM_16BIT, 28),
    MatrixEncoding(AudioFormat.ENCODING_PCM_24BIT_PACKED, 31),
    MatrixEncoding(AudioFormat.ENCODING_PCM_32BIT, 31),
    MatrixEncoding(AudioFormat.ENCODING_PCM_FLOAT, 28),
)

internal val matrixSampleRates = listOf(44100, 48000, 88200, 96000, 176400, 192000)

private val encodingNames = mapOf(
    AudioFormat.ENCODING_INVALID to "INVALID",
    AudioFormat.ENCODING_DEFAULT to "DEFAULT",
    AudioFormat.ENCODING_PCM_16BIT to "PCM_16BIT",
    AudioFormat.ENCODING_PCM_8BIT to "PCM_8BIT",
    AudioFormat.ENCODING_PCM_FLOAT to "PCM_FLOAT",
    AudioFormat.ENCODING_AC3 to "AC3",
    AudioFormat.ENCODING_E_AC3 to "E_AC3",
    AudioFormat.ENCODING_DTS to "DTS",
    AudioFormat.ENCODING_DTS_HD to "DTS_HD",
    AudioFormat.ENCODING_MP3 to "MP3",
    AudioFormat.ENCODING_AAC_LC to "AAC_LC",
    AudioFormat.ENCODING_AAC_HE_V1 to "AAC_HE_V1",
    AudioFormat.ENCODING_AAC_HE_V2 to "AAC_HE_V2",
    AudioFormat.ENCODING_IEC61937 to "IEC61937",
    AudioFormat.ENCODING_DOLBY_TRUEHD to "DOLBY_TRUEHD",
    AudioFormat.ENCODING_AAC_ELD to "AAC_ELD",
    AudioFormat.ENCODING_AAC_XHE to "AAC_XHE",
    AudioFormat.ENCODING_AC4 to "AC4",
    AudioFormat.ENCODING_E_AC3_JOC to "E_AC3_JOC",
    AudioFormat.ENCODING_DOLBY_MAT to "DOLBY_MAT",
    AudioFormat.ENCODING_OPUS to "OPUS",
    AudioFormat.ENCODING_PCM_24BIT_PACKED to "PCM_24BIT_PACKED",
    AudioFormat.ENCODING_PCM_32BIT to "PCM_32BIT",
    AudioFormat.ENCODING_MPEGH_BL_L3 to "MPEGH_BL_L3",
    AudioFormat.ENCODING_MPEGH_BL_L4 to "MPEGH_BL_L4",
    AudioFormat.ENCODING_MPEGH_LC_L3 to "MPEGH_LC_L3",
    AudioFormat.ENCODING_MPEGH_LC_L4 to "MPEGH_LC_L4",
    AudioFormat.ENCODING_DTS_UHD_P1 to "DTS_UHD_P1",
    AudioFormat.ENCODING_DRA to "DRA",
    AudioFormat.ENCODING_DTS_HD_MA to "DTS_HD_MA",
    AudioFormat.ENCODING_DTS_UHD_P2 to "DTS_UHD_P2",
    AudioFormat.ENCODING_DSD to "DSD",
)

internal fun encodingName(encoding: Int): String = encodingNames[encoding] ?: "ENCODING_$encoding"

private val channelMaskNames = mapOf(
    AudioFormat.CHANNEL_OUT_MONO to "MONO",
    AudioFormat.CHANNEL_OUT_STEREO to "STEREO",
    AudioFormat.CHANNEL_OUT_QUAD to "QUAD",
    AudioFormat.CHANNEL_OUT_SURROUND to "SURROUND",
    AudioFormat.CHANNEL_OUT_5POINT1 to "5.1",
    AudioFormat.CHANNEL_OUT_6POINT1 to "6.1",
    AudioFormat.CHANNEL_OUT_7POINT1_SURROUND to "7.1",
    AudioFormat.CHANNEL_OUT_5POINT1POINT2 to "5.1.2",
    AudioFormat.CHANNEL_OUT_5POINT1POINT4 to "5.1.4",
    AudioFormat.CHANNEL_OUT_7POINT1POINT2 to "7.1.2",
    AudioFormat.CHANNEL_OUT_7POINT1POINT4 to "7.1.4",
    AudioFormat.CHANNEL_OUT_9POINT1POINT4 to "9.1.4",
    AudioFormat.CHANNEL_OUT_9POINT1POINT6 to "9.1.6",
)

internal fun channelMaskName(mask: Int): String = channelMaskNames[mask] ?: "0x%x".format(mask)

internal fun directSupportName(flags: Int): String {
    if (flags == AudioManager.DIRECT_PLAYBACK_NOT_SUPPORTED) return "NOT_SUPPORTED"
    val offload = when {
        flags and AudioManager.DIRECT_PLAYBACK_OFFLOAD_GAPLESS_SUPPORTED ==
            AudioManager.DIRECT_PLAYBACK_OFFLOAD_GAPLESS_SUPPORTED -> "OFFLOAD_GAPLESS"
        flags and AudioManager.DIRECT_PLAYBACK_OFFLOAD_SUPPORTED != 0 -> "OFFLOAD"
        else -> null
    }
    val bitstream = "BITSTREAM".takeIf { flags and AudioManager.DIRECT_PLAYBACK_BITSTREAM_SUPPORTED != 0 }
    val known = AudioManager.DIRECT_PLAYBACK_OFFLOAD_GAPLESS_SUPPORTED or AudioManager.DIRECT_PLAYBACK_BITSTREAM_SUPPORTED
    val unknown = (flags and known.inv()).takeIf { it != 0 }?.let { "0x%x".format(it) }
    return listOfNotNull(offload, bitstream, unknown).joinToString("|")
}

private val deviceTypeNames = mapOf(
    AudioDeviceInfo.TYPE_UNKNOWN to "UNKNOWN",
    AudioDeviceInfo.TYPE_BUILTIN_EARPIECE to "BUILTIN_EARPIECE",
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER to "BUILTIN_SPEAKER",
    AudioDeviceInfo.TYPE_WIRED_HEADSET to "WIRED_HEADSET",
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES to "WIRED_HEADPHONES",
    AudioDeviceInfo.TYPE_LINE_ANALOG to "LINE_ANALOG",
    AudioDeviceInfo.TYPE_LINE_DIGITAL to "LINE_DIGITAL",
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO to "BLUETOOTH_SCO",
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP to "BLUETOOTH_A2DP",
    AudioDeviceInfo.TYPE_HDMI to "HDMI",
    AudioDeviceInfo.TYPE_HDMI_ARC to "HDMI_ARC",
    AudioDeviceInfo.TYPE_USB_DEVICE to "USB_DEVICE",
    AudioDeviceInfo.TYPE_USB_ACCESSORY to "USB_ACCESSORY",
    AudioDeviceInfo.TYPE_DOCK to "DOCK",
    AudioDeviceInfo.TYPE_FM to "FM",
    AudioDeviceInfo.TYPE_BUILTIN_MIC to "BUILTIN_MIC",
    AudioDeviceInfo.TYPE_FM_TUNER to "FM_TUNER",
    AudioDeviceInfo.TYPE_TV_TUNER to "TV_TUNER",
    AudioDeviceInfo.TYPE_TELEPHONY to "TELEPHONY",
    AudioDeviceInfo.TYPE_AUX_LINE to "AUX_LINE",
    AudioDeviceInfo.TYPE_IP to "IP",
    AudioDeviceInfo.TYPE_BUS to "BUS",
    AudioDeviceInfo.TYPE_USB_HEADSET to "USB_HEADSET",
    AudioDeviceInfo.TYPE_HEARING_AID to "HEARING_AID",
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE to "BUILTIN_SPEAKER_SAFE",
    AudioDeviceInfo.TYPE_REMOTE_SUBMIX to "REMOTE_SUBMIX",
    AudioDeviceInfo.TYPE_BLE_HEADSET to "BLE_HEADSET",
    AudioDeviceInfo.TYPE_BLE_SPEAKER to "BLE_SPEAKER",
    AudioDeviceInfo.TYPE_HDMI_EARC to "HDMI_EARC",
    AudioDeviceInfo.TYPE_BLE_BROADCAST to "BLE_BROADCAST",
    AudioDeviceInfo.TYPE_DOCK_ANALOG to "DOCK_ANALOG",
    AudioDeviceInfo.TYPE_MULTICHANNEL_GROUP to "MULTICHANNEL_GROUP",
    AudioDeviceInfo.TYPE_BLE_HEARING_AID to "BLE_HEARING_AID",
    AudioDeviceInfo.TYPE_BLE_CENTRAL to "BLE_CENTRAL",
    AudioDeviceInfo.TYPE_BLE_CENTRAL_BROADCAST to "BLE_CENTRAL_BROADCAST",
)

internal fun deviceTypeName(type: Int): String = deviceTypeNames[type] ?: "TYPE_$type"

internal fun mixerBehaviorName(behavior: Int): String = when (behavior) {
    AudioMixerAttributes.MIXER_BEHAVIOR_DEFAULT -> "DEFAULT"
    AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT -> "BIT_PERFECT"
    else -> "BEHAVIOR_$behavior"
}

internal fun IntArray.joinNames(name: (Int) -> String): String = joinToString(",", "[", "]") { name(it) }
