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
    val bytesPerSample = bitDepth / 8
    val whole = length - length % bytesPerSample
    var i = 0
    while (i < whole) {
        val at = offset + i
        if (bytesPerSample == 2) {
            val sample = (src[at].toInt() and 0xff) or (src[at + 1].toInt() shl 8)
            val out = (sample * gain).toInt().coerceIn(PCM16_MIN, PCM16_MAX)
            dst[i] = out.toByte()
            dst[i + 1] = (out shr 8).toByte()
        } else {
            val sample = (src[at].toInt() and 0xff) or (src[at + 1].toInt() and 0xff shl 8) or (src[at + 2].toInt() shl 16)
            val out = (sample * gain).toInt().coerceIn(PCM24_MIN, PCM24_MAX)
            dst[i] = out.toByte()
            dst[i + 1] = (out shr 8).toByte()
            dst[i + 2] = (out shr 16).toByte()
        }
        i += bytesPerSample
    }
    src.copyInto(dst, whole, offset + whole, offset + length)
}
