package com.skullpluggery.casaamp.playback

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private fun pcm24(samples: IntArray): ByteArray = ByteArray(samples.size * 3).also { out ->
    samples.forEachIndexed { i, s ->
        out[i * 3] = s.toByte()
        out[i * 3 + 1] = (s shr 8).toByte()
        out[i * 3 + 2] = (s shr 16).toByte()
    }
}

private fun pcm16(samples: IntArray): ByteArray = ByteArray(samples.size * 2).also { out ->
    samples.forEachIndexed { i, s ->
        out[i * 2] = s.toByte()
        out[i * 2 + 1] = (s shr 8).toByte()
    }
}

private fun samples16(bytes: ByteArray, count: Int): IntArray =
    IntArray(count) { (bytes[it * 2].toInt() and 0xff) or (bytes[it * 2 + 1].toInt() shl 8) }

class DitherTest {
    private fun reduce(input: ByteArray, depth: Int, gain: Float, seed: Int = 1, to: Float = gain): IntArray {
        val count = input.size / (depth / 8)
        val out = ByteArray(count * 2)
        val written = requantize16(input, 0, input.size, depth, channels = 2, from = gain, to = to, dither = TpdfDither(seed), dst = out)
        assertEquals(count * 2, written)
        return samples16(out, count)
    }

    @Test
    fun theGeneratorIsTriangularWithAPeakOfOneStep() {
        val dither = TpdfDither(7)
        val values = DoubleArray(200_000) { dither.next().toDouble() }
        assertTrue(values.all { it > -1.0 && it < 1.0 })
        val mean = values.average()
        val variance = values.sumOf { (it - mean) * (it - mean) } / values.size
        assertTrue(abs(mean) < 0.01, "mean $mean")
        assertTrue(abs(variance - 1.0 / 6) < 0.01, "variance $variance")
        assertTrue(values.count { abs(it) < 0.1 } > 3 * values.count { abs(it) > 0.9 })
    }

    @Test
    fun theSameSeedGivesTheSameOutput() {
        val input = pcm24(IntArray(4096) { Random(3).nextInt(-8_000_000, 8_000_000) })
        assertContentEquals(reduce(input, 24, 1f, seed = 5), reduce(input, 24, 1f, seed = 5))
        assertFalse(reduce(input, 24, 1f, seed = 5).contentEquals(reduce(input, 24, 1f, seed = 6)))
    }

    @Test
    fun theDitherAddsAtMostOneStepToTheRoundedValue() {
        val random = Random(11)
        val values = IntArray(50_000) { random.nextInt(-8_388_000, 8_388_000) }
        val out = reduce(pcm24(values), 24, 1f)
        values.forEachIndexed { i, s ->
            val exact = s / 256.0
            assertTrue(abs(out[i] - exact.roundToInt()) <= 1, "sample $s gave ${out[i]}")
            assertTrue(abs(out[i] - exact) < 1.5, "sample $s gave ${out[i]}")
        }
    }

    @Test
    fun theLongRunErrorHasNoBias() {
        val level = 100
        val out = reduce(pcm24(IntArray(100_000) { level }), 24, 1f)
        val mean = out.average()
        assertTrue(abs(mean - level / 256.0) < 0.01, "mean $mean")
    }

    @Test
    fun aGainOn16BitIsDitheredWithoutBias() {
        val out = reduce(pcm16(IntArray(100_000) { 3 }), 16, 0.5f)
        assertTrue(abs(out.average() - 1.5) < 0.01, "mean ${out.average()}")
        assertTrue(out.all { it in 0..3 })
    }

    @Test
    fun digitalSilenceStaysSilentAtEveryGain() {
        listOf(1f, 0.5f, 0.01f).forEach { gain ->
            assertTrue(reduce(pcm24(IntArray(2048)), 24, gain).all { it == 0 })
            assertTrue(reduce(pcm16(IntArray(2048)), 16, gain).all { it == 0 })
        }
    }

    @Test
    fun aMutedRampEndsInSilence() {
        val out = reduce(pcm16(IntArray(2048) { 1000 }), 16, gain = 1f, to = 0f)
        assertEquals(0, out.last())
        assertTrue(abs(out.first() - 1000) <= 1)
        assertTrue(reduce(pcm16(IntArray(64) { 1000 }), 16, 0f).all { it == 0 })
    }

    @Test
    fun fullScaleIsClampedNotWrapped() {
        val out = reduce(pcm24(IntArray(4096) { 8_388_607 }) + pcm24(IntArray(4096) { -8_388_608 }), 24, 1f)
        assertTrue(out.take(4096).all { it in 32_766..32_767 })
        assertTrue(out.drop(4096).all { it in -32_768..-32_767 })
    }
}
