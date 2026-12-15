package com.skullpluggery.casaamp.playback

private const val FULL_LEVEL = 100f
private const val PCM16_MIN = -32768
private const val PCM16_MAX = 32767
private const val PCM24_MIN = -8388608
private const val PCM24_MAX = 8388607

fun gainFor(level: Int, muted: Boolean): Float {
    if (muted || level <= 0) return 0f
    if (level >= FULL_LEVEL) return 1f
    val fraction = level / FULL_LEVEL
    return fraction * fraction
}

fun scalePcm(src: ByteArray, offset: Int, length: Int, bitDepth: Int, gain: Float, dst: ByteArray) {
    rampPcm(src, offset, length, bitDepth, channels = 1, from = gain, to = gain, dst)
}

/* Frame i of n gets from + (to - from) * i / (n - 1): the first frame plays at the old gain and the
   last at the new one, so a change of volume does not click. */
fun rampPcm(src: ByteArray, offset: Int, length: Int, bitDepth: Int, channels: Int, from: Float, to: Float, dst: ByteArray) {
    val bytesPerSample = bitDepth / 8
    val bytesPerFrame = bytesPerSample * channels
    val frames = length / bytesPerFrame
    val step = if (frames > 1) (to - from) / (frames - 1) else 0f
    var frame = 0
    while (frame < frames) {
        val gain = if (frame == frames - 1 && frames > 1) to else from + step * frame
        var sample = 0
        while (sample < channels) {
            val at = frame * bytesPerFrame + sample * bytesPerSample
            scaleSample(src, offset + at, dst, at, bytesPerSample, gain)
            sample++
        }
        frame++
    }
    var at = frames * bytesPerFrame
    while (at + bytesPerSample <= length) {
        scaleSample(src, offset + at, dst, at, bytesPerSample, to)
        at += bytesPerSample
    }
    src.copyInto(dst, at, offset + at, offset + length)
}

private fun scaleSample(src: ByteArray, from: Int, dst: ByteArray, to: Int, bytesPerSample: Int, gain: Float) {
    if (bytesPerSample == 2) {
        val sample = (src[from].toInt() and 0xff) or (src[from + 1].toInt() shl 8)
        val out = (sample * gain).toInt().coerceIn(PCM16_MIN, PCM16_MAX)
        dst[to] = out.toByte()
        dst[to + 1] = (out shr 8).toByte()
    } else {
        val sample = (src[from].toInt() and 0xff) or (src[from + 1].toInt() and 0xff shl 8) or (src[from + 2].toInt() shl 16)
        val out = (sample * gain).toInt().coerceIn(PCM24_MIN, PCM24_MAX)
        dst[to] = out.toByte()
        dst[to + 1] = (out shr 8).toByte()
        dst[to + 2] = (out shr 16).toByte()
    }
}
