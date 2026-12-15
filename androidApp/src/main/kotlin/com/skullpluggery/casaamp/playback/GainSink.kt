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
       16-bit result is requantised with dither; a 16-bit stream at full gain passes through untouched. */
    private inner class GainHandle(
        private val handle: SinkHandle,
        private val inDepth: Int,
        private val outDepth: Int,
        private val channels: Int,
    ) : SinkHandle by handle {
        private var scratch = ByteArray(0)
        private var applied = gain.value
        private val dither = TpdfDither(STREAM_SEED)

        override fun write(pcm: ByteArray, offset: Int, length: Int): Int {
            val target = gain.value
            if (target == applied && target == 1f && inDepth == outDepth) return handle.write(pcm, offset, length)
            val outLength = length / (inDepth / 8) * (outDepth / 8)
            if (scratch.size < outLength) scratch = ByteArray(outLength)
            if (outDepth == OUTPUT_16_BIT) {
                requantize16(pcm, offset, length, inDepth, channels, applied, target, dither, scratch)
            } else {
                rampPcm(pcm, offset, length, inDepth, channels, applied, target, scratch)
            }
            applied = target
            return if (writeAll(outLength)) length else -1
        }

        /* The module counts what was accepted in its own bytes, which differ from ours after a depth change,
           so the whole chunk is written here rather than handed back half done. */
        private fun writeAll(outLength: Int): Boolean {
            var at = 0
            while (at < outLength) {
                val written = handle.write(scratch, at, outLength - at)
                if (written <= 0) return false
                at += written
            }
            return true
        }

        override fun flush() {
            handle.flush()
            applied = gain.value
        }
    }
}
