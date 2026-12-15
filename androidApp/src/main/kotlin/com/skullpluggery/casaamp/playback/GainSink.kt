package com.skullpluggery.casaamp.playback

import io.music_assistant.sendspin.api.AudioSink
import io.music_assistant.sendspin.api.SinkFormat
import io.music_assistant.sendspin.api.SinkHandle
import kotlinx.coroutines.flow.StateFlow

private val scalableDepths = setOf(16, 24)

class GainSink(private val delegate: AudioSink, private val gain: StateFlow<Float>) : AudioSink {
    override fun open(format: SinkFormat): SinkHandle {
        val handle = delegate.open(format)
        return if (format.isPcm && format.bitDepth in scalableDepths) GainHandle(handle, format.bitDepth, format.channels) else handle
    }

    /* write() runs on the module's audio thread: it reads the gain without a lock and reuses one
       scratch buffer, grown only when a larger chunk arrives. A new gain is ramped in across one chunk. */
    private inner class GainHandle(
        private val handle: SinkHandle,
        private val bitDepth: Int,
        private val channels: Int,
    ) : SinkHandle by handle {
        private var scratch = ByteArray(0)
        private var applied = gain.value

        override fun write(pcm: ByteArray, offset: Int, length: Int): Int {
            val target = gain.value
            if (target == applied && target == 1f) return handle.write(pcm, offset, length)
            if (scratch.size < length) scratch = ByteArray(length)
            rampPcm(pcm, offset, length, bitDepth, channels, applied, target, scratch)
            applied = target
            return handle.write(scratch, 0, length)
        }

        override fun flush() {
            handle.flush()
            applied = gain.value
        }
    }
}
