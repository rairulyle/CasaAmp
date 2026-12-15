package com.skullpluggery.casaamp.playback

import io.music_assistant.sendspin.api.AudioSink
import io.music_assistant.sendspin.api.SinkFormat
import io.music_assistant.sendspin.api.SinkHandle
import kotlinx.coroutines.flow.StateFlow

private val scalableDepths = setOf(16, 24)
private const val OUTPUT_16_BIT = 16
private const val STREAM_SEED = 0x6A09E667

class GainSink(
    private val delegate: AudioSink,
    private val gain: StateFlow<Float>,
    private val reduceTo16Bit: () -> Boolean = { false },
) : AudioSink {
    override fun open(format: SinkFormat): SinkHandle {
        if (!format.isPcm || format.bitDepth !in scalableDepths) return delegate.open(format)
        val outDepth = if (format.bitDepth > OUTPUT_16_BIT && reduceTo16Bit()) OUTPUT_16_BIT else format.bitDepth
        return GainHandle(delegate.open(format.copy(bitDepth = outDepth)), format.bitDepth, outDepth, format.channels)
    }

    /* write() runs on the module's audio thread: it reads the gain without a lock and reuses one scratch
       buffer, grown only when a larger chunk arrives. A new gain is ramped in across one chunk. Any
       16-bit result is requantised with dither; a 16-bit stream at full gain passes through untouched.
       Only whole frames reach the track: a write that ends inside a frame keeps the rest for the next. */
    private inner class GainHandle(
        private val handle: SinkHandle,
        private val inDepth: Int,
        private val outDepth: Int,
        private val channels: Int,
    ) : SinkHandle by handle {
        private val frameBytes = channels * inDepth / 8
        private val pending = ByteArray(frameBytes)
        private var pendingCount = 0
        private var scratch = ByteArray(0)
        private var applied = gain.value
        private val dither = TpdfDither(STREAM_SEED)

        override fun write(pcm: ByteArray, offset: Int, length: Int): Int {
            val target = gain.value
            val end = offset + length
            var at = offset
            if (pendingCount > 0) {
                val taken = minOf(frameBytes - pendingCount, length)
                pcm.copyInto(pending, pendingCount, at, at + taken)
                pendingCount += taken
                at += taken
                if (pendingCount < frameBytes) return length
                pendingCount = 0
                if (!writeFrames(pending, 0, frameBytes, applied, applied)) return -1
            }
            val whole = (end - at) / frameBytes * frameBytes
            if (whole > 0) {
                if (!writeFrames(pcm, at, whole, applied, target)) return -1
                applied = target
                at += whole
            }
            pcm.copyInto(pending, 0, at, end)
            pendingCount = end - at
            return length
        }

        private fun writeFrames(src: ByteArray, offset: Int, length: Int, from: Float, to: Float): Boolean {
            if (from == 1f && to == 1f && inDepth == outDepth) return writeFully(src, offset, length)
            val outLength = length / (inDepth / 8) * (outDepth / 8)
            if (scratch.size < outLength) scratch = ByteArray(outLength)
            if (outDepth == OUTPUT_16_BIT) {
                requantize16(src, offset, length, inDepth, channels, from, to, dither, scratch)
            } else {
                rampPcm(src, offset, length, inDepth, channels, from, to, scratch)
            }
            return writeFully(scratch, 0, outLength)
        }

        /* The module counts what was accepted in its own bytes, which differ from ours after a depth change,
           so every chunk is written whole here rather than handed back half done. */
        private fun writeFully(buffer: ByteArray, offset: Int, length: Int): Boolean {
            var at = offset
            val end = offset + length
            while (at < end) {
                val written = handle.write(buffer, at, end - at)
                if (written <= 0) return false
                at += written
            }
            return true
        }

        override fun flush() {
            handle.flush()
            pendingCount = 0
            applied = gain.value
        }
    }
}
