package com.skullpluggery.casaamp.playback

import kotlin.math.floor

private const val PCM16_MIN = -32768f
private const val PCM16_MAX = 32767f
private const val PCM24_PER_PCM16 = 256f
private const val UNIT_SCALE = 1f / 16_777_216f
private const val FALLBACK_SEED = 0x2545F491

/* Two xorshift32 draws per value give triangular noise of one 16-bit step at its peak. It runs on the
   audio thread, so it keeps its state in one Int and returns a primitive Float. */
class TpdfDither(seed: Int) {
    private var state = if (seed == 0) FALLBACK_SEED else seed

    fun next(): Float = uniform() + uniform() - 1f

    private fun uniform(): Float {
        var x = state
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        state = x
        return (x ushr 8) * UNIT_SCALE
    }
}

/* Frame i of n gets from + (to - from) * i / (n - 1), as in rampPcm. A sample that scales to exactly zero
   stays zero, so digital silence and a muted output stay silent instead of carrying dither noise. Writes
   16-bit samples into [dst] and returns the bytes written. */
fun requantize16(
    src: ByteArray,
    offset: Int,
    length: Int,
    inDepth: Int,
    channels: Int,
    from: Float,
    to: Float,
    dither: TpdfDither,
    dst: ByteArray,
): Int {
    val bytesPerSample = inDepth / 8
    val frames = length / (bytesPerSample * channels)
    val step = if (frames > 1) (to - from) / (frames - 1) else 0f
    val scale = if (inDepth == 24) 1f / PCM24_PER_PCM16 else 1f
    var frame = 0
    var at = offset
    var out = 0
    while (frame < frames) {
        val gain = (if (frame == frames - 1 && frames > 1) to else from + step * frame) * scale
        var channel = 0
        while (channel < channels) {
            writeSample16(dst, out, readSample(src, at, bytesPerSample) * gain, dither)
            at += bytesPerSample
            out += 2
            channel++
        }
        frame++
    }
    val end = offset + length
    while (at + bytesPerSample <= end) {
        writeSample16(dst, out, readSample(src, at, bytesPerSample) * to * scale, dither)
        at += bytesPerSample
        out += 2
    }
    return out
}

private fun writeSample16(dst: ByteArray, at: Int, value: Float, dither: TpdfDither) {
    val sample = if (value == 0f) 0 else floor(value + dither.next() + 0.5f).coerceIn(PCM16_MIN, PCM16_MAX).toInt()
    dst[at] = sample.toByte()
    dst[at + 1] = (sample shr 8).toByte()
}

private fun readSample(src: ByteArray, at: Int, bytesPerSample: Int): Int = if (bytesPerSample == 2) {
    (src[at].toInt() and 0xff) or (src[at + 1].toInt() shl 8)
} else {
    (src[at].toInt() and 0xff) or (src[at + 1].toInt() and 0xff shl 8) or (src[at + 2].toInt() shl 16)
}
