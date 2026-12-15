package com.skullpluggery.casaamp.debug

import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AudioProbeModelTest {
    @Test
    fun candidatesAreTheFixedListInOrder() {
        assertEquals(
            listOf(
                "1 plain stereo 16-bit 44100",
                "2 plain stereo 16-bit 96000",
                "3 offloaded stereo 16-bit 44100",
                "4 plain 5.1 16-bit 44100",
                "5 plain 5.1 16-bit 96000",
                "6 plain 5.1 16-bit 192000",
                "7 plain 7.1 16-bit 96000",
                "8 tunnelled stereo 16-bit 44100",
                "9 plain stereo 24-bit 96000",
                "10 plain 5.1 24-bit 96000",
            ),
            playCandidates.map { "${it.number} ${it.label}" },
        )
    }

    @Test
    fun candidatesCarryTheirFormatAndApiLevel() {
        val byNumber = playCandidates.associateBy { it.number }
        assertEquals(AudioFormat.CHANNEL_OUT_7POINT1_SURROUND, byNumber.getValue(7).layout.channelMask)
        assertEquals(AudioFormat.ENCODING_PCM_24BIT_PACKED, byNumber.getValue(9).encoding)
        assertEquals(29, byNumber.getValue(3).minSdk)
        assertEquals(listOf(9, 10), playCandidates.filter { it.minSdk == 31 }.map { it.number })
        assertEquals(listOf(3), playCandidates.filter { it.path == ProbePath.OFFLOAD }.map { it.number })
        assertEquals(listOf(8), playCandidates.filter { it.path == ProbePath.TUNNEL }.map { it.number })
    }

    @Test
    fun onlySelectsOneCandidate() {
        assertEquals(listOf(6), candidatesToRun(6).map { it.number })
        assertEquals(playCandidates, candidatesToRun(0))
        assertEquals(emptyList(), candidatesToRun(42))
    }

    @Test
    fun everyCandidateBufferIsWholeFramesOfSilence() {
        playCandidates.forEach { candidate ->
            val chunk = silenceChunk(candidate, 20)
            val expectedFrames = candidate.sampleRate / 50
            assertEquals(expectedFrames * candidate.frameSize, chunk.size, candidate.label)
            assertTrue(chunk.all { it == 0.toByte() }, candidate.label)
        }
    }

    @Test
    fun frameSizesMatchLayoutAndEncoding() {
        val sizes = playCandidates.associate { it.number to it.frameSize }
        assertEquals(4, sizes[1])
        assertEquals(12, sizes[4])
        assertEquals(16, sizes[7])
        assertEquals(6, sizes[9])
        assertEquals(18, sizes[10])
    }

    @Test
    fun timestampsAreNanosecondsOfFramesWritten() {
        assertEquals(0L, frameTimestampNs(0, 44100))
        assertEquals(1_000_000_000L, frameTimestampNs(44100, 44100))
        assertEquals(20_000_000L, frameTimestampNs(882, 44100))
    }

    @Test
    fun namesEncodings() {
        assertEquals("PCM_16BIT", encodingName(AudioFormat.ENCODING_PCM_16BIT))
        assertEquals("PCM_24BIT_PACKED", encodingName(AudioFormat.ENCODING_PCM_24BIT_PACKED))
        assertEquals("PCM_32BIT", encodingName(AudioFormat.ENCODING_PCM_32BIT))
        assertEquals("PCM_FLOAT", encodingName(AudioFormat.ENCODING_PCM_FLOAT))
        assertEquals("E_AC3_JOC", encodingName(AudioFormat.ENCODING_E_AC3_JOC))
        assertEquals("ENCODING_999", encodingName(999))
    }

    @Test
    fun namesChannelMasks() {
        assertEquals("STEREO", channelMaskName(AudioFormat.CHANNEL_OUT_STEREO))
        assertEquals("5.1", channelMaskName(AudioFormat.CHANNEL_OUT_5POINT1))
        assertEquals("7.1", channelMaskName(AudioFormat.CHANNEL_OUT_7POINT1_SURROUND))
        assertEquals("0x3", channelMaskName(3))
        assertEquals("[STEREO,5.1]", intArrayOf(AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.CHANNEL_OUT_5POINT1).joinNames(::channelMaskName))
    }

    @Test
    fun namesDirectSupportFlags() {
        assertEquals("NOT_SUPPORTED", directSupportName(AudioManager.DIRECT_PLAYBACK_NOT_SUPPORTED))
        assertEquals("OFFLOAD", directSupportName(AudioManager.DIRECT_PLAYBACK_OFFLOAD_SUPPORTED))
        assertEquals("OFFLOAD_GAPLESS", directSupportName(AudioManager.DIRECT_PLAYBACK_OFFLOAD_GAPLESS_SUPPORTED))
        assertEquals("BITSTREAM", directSupportName(AudioManager.DIRECT_PLAYBACK_BITSTREAM_SUPPORTED))
        assertEquals(
            "OFFLOAD_GAPLESS|BITSTREAM",
            directSupportName(AudioManager.DIRECT_PLAYBACK_OFFLOAD_GAPLESS_SUPPORTED or AudioManager.DIRECT_PLAYBACK_BITSTREAM_SUPPORTED),
        )
        assertEquals("OFFLOAD|0x10", directSupportName(AudioManager.DIRECT_PLAYBACK_OFFLOAD_SUPPORTED or 0x10))
    }

    @Test
    fun namesDeviceTypesAndMixerBehaviors() {
        assertEquals("HDMI", deviceTypeName(AudioDeviceInfo.TYPE_HDMI))
        assertEquals("HDMI_EARC", deviceTypeName(AudioDeviceInfo.TYPE_HDMI_EARC))
        assertEquals("TYPE_999", deviceTypeName(999))
        assertEquals("BIT_PERFECT", mixerBehaviorName(AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT))
        assertEquals("DEFAULT", mixerBehaviorName(AudioMixerAttributes.MIXER_BEHAVIOR_DEFAULT))
    }
}
