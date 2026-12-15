package com.skullpluggery.casaamp.playback

import io.music_assistant.sendspin.api.AudioCodec
import io.music_assistant.sendspin.api.AudioSink
import io.music_assistant.sendspin.api.SinkEvent
import io.music_assistant.sendspin.api.SinkFormat
import io.music_assistant.sendspin.api.SinkHandle
import io.music_assistant.sendspin.api.SinkPosition
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertSame

private class Write(val buffer: ByteArray, val offset: Int, val length: Int, val bytes: List<Byte>)

private class RecordingHandle : SinkHandle {
    val writes = mutableListOf<Write>()
    override fun write(pcm: ByteArray, offset: Int, length: Int): Int {
        writes += Write(pcm, offset, length, pcm.copyOfRange(offset, offset + length).toList())
        return length
    }
    override fun pause() = Unit
    override fun resume() = Unit
    override fun flush() = Unit
    override fun position(): SinkPosition? = null
    override fun underrunCount(): Int = 0
    override val latencyMicros: Long? = null
    override val events: Flow<SinkEvent> = emptyFlow()
    override fun close() = Unit
}

private class RecordingSink : AudioSink {
    val handle = RecordingHandle()
    override fun open(format: SinkFormat): SinkHandle = handle
}

class GainSinkTest {
    private val delegate = RecordingSink()
    private val gain = MutableStateFlow(1f)
    private val sink = GainSink(delegate, gain)
    private val pcm16 = byteArrayOf(0x10, 0x00, 0xe8.toByte(), 0x03, 0x18, 0xfc.toByte())

    @Test
    fun fullGainPassesTheCallersBufferThrough() {
        val handle = sink.open(SinkFormat(48000, 2, 16))
        handle.write(pcm16, 2, 4)
        val write = delegate.handle.writes.single()
        assertSame(pcm16, write.buffer)
        assertEquals(2, write.offset)
        assertEquals(4, write.length)
    }

    @Test
    fun lowerGainScalesIntoAReusedScratchBuffer() {
        gain.value = 0.25f
        val handle = sink.open(SinkFormat(48000, 2, 16))
        handle.write(pcm16, 2, 4)
        handle.write(pcm16, 0, 2)
        val (first, second) = delegate.handle.writes
        assertEquals(listOf<Byte>(0xfa.toByte(), 0x00, 0x06, 0xff.toByte()), first.bytes)
        assertEquals(listOf<Byte>(0x04, 0x00), second.bytes)
        assertSame(first.buffer, second.buffer)
        assertEquals(0, second.offset)
        assertContentEquals(byteArrayOf(0x10, 0x00, 0xe8.toByte(), 0x03, 0x18, 0xfc.toByte()), pcm16)
    }

    @Test
    fun aGainChangeRampsAcrossOneChunkThenHolds() {
        val handle = sink.open(SinkFormat(48000, 1, 16))
        val chunk = byteArrayOf(0xe8.toByte(), 0x03, 0xe8.toByte(), 0x03, 0xe8.toByte(), 0x03)
        gain.value = 0f
        handle.write(chunk, 0, 6)
        handle.write(chunk, 0, 6)
        val (ramp, held) = delegate.handle.writes
        assertEquals(listOf<Byte>(0xe8.toByte(), 0x03, 0xf4.toByte(), 0x01, 0x00, 0x00), ramp.bytes)
        assertEquals(List<Byte>(6) { 0 }, held.bytes)
    }

    @Test
    fun aGainChangeDuringAFlushDoesNotRampFromTheStaleGain() {
        val handle = sink.open(SinkFormat(48000, 1, 16))
        val chunk = byteArrayOf(0xe8.toByte(), 0x03, 0xe8.toByte(), 0x03, 0xe8.toByte(), 0x03)
        handle.write(chunk, 0, 6)
        handle.flush()
        gain.value = 0f
        handle.flush()
        handle.write(chunk, 0, 6)
        assertEquals(List<Byte>(6) { 0 }, delegate.handle.writes.last().bytes)
    }

    @Test
    fun compressedOrUnknownFormatsAreNotTouched() {
        gain.value = 0.5f
        assertSame(delegate.handle, sink.open(SinkFormat(48000, 2, 16, codec = AudioCodec.FLAC)))
        assertSame(delegate.handle, sink.open(SinkFormat(48000, 2, 32)))
    }
}
