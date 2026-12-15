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
        ByteArray(length).also { scalePcm(src, offset, length, bitDepth, gain, it) }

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
        scalePcm(src, 3, 4, 16, 0.5f, dst)
        assertContentEquals(pcm16(500, 1000) + byteArrayOf(7, 7), dst)
    }

    @Test
    fun trailingPartialSampleIsCopied() {
        assertContentEquals(pcm16(500) + byteArrayOf(0x55), scaled(pcm16(1000) + byteArrayOf(0x55), 16, 0.5f))
        assertContentEquals(pcm24(500) + byteArrayOf(0x11, 0x22), scaled(pcm24(1000) + byteArrayOf(0x11, 0x22), 24, 0.5f))
    }

    @Test
    fun zeroGainIsSilence() {
        assertContentEquals(ByteArray(8), scaled(pcm16(1000, -1000, 32767, -32768), 16, 0f))
        assertContentEquals(ByteArray(6), scaled(pcm24(8388607, -8388608), 24, 0f))
    }
}
