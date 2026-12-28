package com.skullpluggery.casaamp.playback

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class PcmTest {
    private fun pcm16(vararg samples: Int): ByteArray =
        samples.flatMap { listOf((it and 0xff).toByte(), (it shr 8 and 0xff).toByte()) }.toByteArray()

    private fun pcm24(vararg samples: Int): ByteArray =
        samples.flatMap { listOf((it and 0xff).toByte(), (it shr 8 and 0xff).toByte(), (it shr 16 and 0xff).toByte()) }.toByteArray()

    private fun scaled(src: ByteArray, bitDepth: Int, gain: Float, offset: Int = 0, length: Int = src.size - offset): ByteArray =
        ByteArray(length).also { rampPcm(src, offset, length, bitDepth, channels = 1, from = gain, to = gain, dst = it) }

    @Test
    fun gainCurve() {
        assertEquals(1f, gainFor(100, false))
        assertEquals(0.25f, gainFor(50, false))
        assertEquals(0f, gainFor(0, false))
        assertEquals(0f, gainFor(80, true))
        assertEquals(1f, gainFor(150, false))
        assertEquals(0f, gainFor(-5, false))
    }

    @Test
    fun scales16BitSamples() {
        assertContentEquals(pcm16(500, -500, 16383, -16384), scaled(pcm16(1000, -1000, 32767, -32768), 16, 0.5f))
    }

    @Test
    fun scales24BitPackedSamples() {
        val out = scaled(pcm24(8388607, -8388608), 24, 0.5f)
        assertContentEquals(pcm24(4194303, -4194304), out)
        assertContentEquals(byteArrayOf(0xff.toByte(), 0xff.toByte(), 0x3f), out.copyOfRange(0, 3))
    }

    @Test
    fun clampsWhenGainAboveOne() {
        assertContentEquals(pcm16(32767, -32768, 200), scaled(pcm16(20000, -20000, 100), 16, 2f))
        assertContentEquals(pcm24(8388607, -8388608), scaled(pcm24(6000000, -6000000), 24, 2f))
    }

    @Test
    fun respectsOffsetAndLength() {
        val src = byteArrayOf(9, 9, 9) + pcm16(1000, 2000) + byteArrayOf(9)
        val dst = ByteArray(6) { 7 }
        rampPcm(src, 3, 4, 16, channels = 1, from = 0.5f, to = 0.5f, dst = dst)
        assertContentEquals(pcm16(500, 1000) + byteArrayOf(7, 7), dst)
    }

    @Test
    fun trailingPartialSampleIsCopied() {
        assertContentEquals(pcm16(500) + byteArrayOf(0x55), scaled(pcm16(1000) + byteArrayOf(0x55), 16, 0.5f))
        assertContentEquals(pcm24(500) + byteArrayOf(0x11, 0x22), scaled(pcm24(1000) + byteArrayOf(0x11, 0x22), 24, 0.5f))
    }

    private fun ramped(src: ByteArray, bitDepth: Int, channels: Int, from: Float, to: Float): ByteArray =
        ByteArray(src.size).also { rampPcm(src, 0, src.size, bitDepth, channels, from, to, it) }

    @Test
    fun rampsLinearlyAcrossTheChunk() {
        val stereo16 = pcm16(1000, -1000, 1000, -1000, 1000, -1000, 1000, -1000, 1000, -1000)
        assertContentEquals(
            pcm16(1000, -1000, 750, -750, 500, -500, 250, -250, 0, 0),
            ramped(stereo16, 16, 2, 1f, 0f),
        )
        val stereo24 = pcm24(8000000, -8000000, 8000000, -8000000, 8000000, -8000000)
        assertContentEquals(
            pcm24(0, 0, 2000000, -2000000, 4000000, -4000000),
            ramped(stereo24, 24, 2, 0f, 0.5f),
        )
    }

    @Test
    fun aRampToZeroEndsSilent() {
        val out = ramped(pcm16(30000, -30000, 12345, -12345, 777, -777), 16, 2, 0.8f, 0f)
        assertContentEquals(byteArrayOf(0, 0, 0, 0), out.copyOfRange(8, 12))
    }

    @Test
    fun rampRespectsOffsetAndCopiesAPartialSample() {
        val src = byteArrayOf(9) + pcm16(1000, 1000, 1000, 1000) + byteArrayOf(0x55)
        val dst = ByteArray(9)
        rampPcm(src, 1, 9, 16, 2, 1f, 0.5f, dst)
        assertContentEquals(pcm16(1000, 1000, 500, 500) + byteArrayOf(0x55), dst)
    }

    @Test
    fun zeroGainIsSilence() {
        assertContentEquals(ByteArray(8), scaled(pcm16(1000, -1000, 32767, -32768), 16, 0f))
        assertContentEquals(ByteArray(6), scaled(pcm24(8388607, -8388608), 24, 0f))
    }
}
