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
import java.lang.management.ManagementFactory
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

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
    var opened: SinkFormat? = null
    override fun open(format: SinkFormat): SinkHandle = handle.also { opened = format }
}

private class DiscardingHandle : SinkHandle {
    override fun write(pcm: ByteArray, offset: Int, length: Int): Int = length
    override fun pause() = Unit
    override fun resume() = Unit
    override fun flush() = Unit
    override fun position(): SinkPosition? = null
    override fun underrunCount(): Int = 0
    override val latencyMicros: Long? = null
    override val events: Flow<SinkEvent> = emptyFlow()
    override fun close() = Unit
}

private fun Write.samples16(): List<Int> = bytes.chunked(2).map { (lo, hi) -> (lo.toInt() and 0xff) or (hi.toInt() shl 8) }

private fun assertNear(expected: List<Int>, actual: List<Int>) {
    assertEquals(expected.size, actual.size)
    expected.zip(actual).forEach { (e, a) -> assertTrue(abs(e - a) <= 1, "expected $expected, got $actual") }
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
    fun fullGainIsBitExact() {
        val handle = sink.open(SinkFormat(48000, 1, 16))
        handle.write(pcm16, 0, 6)
        assertEquals(pcm16.toList(), delegate.handle.writes.single().bytes)
    }

    @Test
    fun lowerGainScalesWithDitherIntoAReusedScratchBuffer() {
        gain.value = 0.25f
        val handle = sink.open(SinkFormat(48000, 2, 16))
        handle.write(pcm16, 2, 4)
        handle.write(pcm16, 0, 4)
        val (first, second) = delegate.handle.writes
        assertNear(listOf(250, -250), first.samples16())
        assertNear(listOf(4, 250), second.samples16())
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
        assertNear(listOf(1000, 500, 0), ramp.samples16())
        assertEquals(0, ramp.samples16().last())
        assertEquals(List<Byte>(6) { 0 }, held.bytes)
    }

    @Test
    fun aGainChangeDuringAFlushDoesNotRampFromTheStaleGain() {
        val handle = sink.open(SinkFormat(48000, 1, 16))
        val chunk = byteArrayOf(0xe8.toByte(), 0x03, 0xe8.toByte(), 0x03, 0xe8.toByte(), 0x03)
        handle.write(chunk, 0, 6)
        gain.value = 0f
        handle.flush()
        handle.write(chunk, 0, 6)
        assertEquals(List<Byte>(6) { 0 }, delegate.handle.writes.last().bytes)
    }

    @Test
    fun a24BitStreamOnA16BitOutputOpensA16BitTrackAndReduces() {
        val reducing = GainSink(delegate, gain, reduceTo16Bit = { true })
        val pcm24 = byteArrayOf(0x00, 0x10, 0x00, 0x00, 0xf0.toByte(), 0xff.toByte(), 0x00, 0x00, 0x00, 0x7f, 0x00, 0x01)
        val handle = reducing.open(SinkFormat(48000, 2, 24))
        assertEquals(SinkFormat(48000, 2, 16), delegate.opened)
        assertEquals(pcm24.size, handle.write(pcm24, 0, pcm24.size))
        assertNear(listOf(16, -16, 0, 256), delegate.handle.writes.single().samples16())
        assertEquals(0, delegate.handle.writes.single().samples16()[2])
    }

    @Test
    fun a24BitStreamStays24BitWhenTheOutputIsNotKnownToBe16Bit() {
        val handle = sink.open(SinkFormat(48000, 2, 24))
        assertEquals(SinkFormat(48000, 2, 24), delegate.opened)
        val pcm24 = byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05, 0x06)
        handle.write(pcm24, 0, 6)
        assertSame(pcm24, delegate.handle.writes.single().buffer)
    }

    @Test
    fun a16BitStreamIsUnchangedByAReducingSink() {
        val handle = GainSink(delegate, gain, reduceTo16Bit = { true }).open(SinkFormat(48000, 2, 16))
        assertEquals(SinkFormat(48000, 2, 16), delegate.opened)
        handle.write(pcm16, 0, 6)
        assertSame(pcm16, delegate.handle.writes.single().buffer)
    }

    @Test
    fun aWriteEndingInsideAFrameKeepsTheRestForTheNextWrite() {
        val handle = sink.open(SinkFormat(48000, 2, 16))
        val pcm = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        assertEquals(6, handle.write(pcm, 0, 6))
        assertEquals(2, handle.write(pcm, 6, 2))
        assertEquals(listOf(4, 4), delegate.handle.writes.map { it.length })
        assertEquals(pcm.toList(), delegate.handle.writes.flatMap { it.bytes })
    }

    @Test
    fun aSplitFrameIsScaledOnceItIsWhole() {
        gain.value = 0.5f
        val handle = sink.open(SinkFormat(48000, 2, 16))
        val pcm = byteArrayOf(0xe8.toByte(), 0x03, 0xe8.toByte(), 0x03, 0xe8.toByte(), 0x03, 0xe8.toByte(), 0x03)
        assertEquals(3, handle.write(pcm, 0, 3))
        assertEquals(emptyList(), delegate.handle.writes)
        assertEquals(5, handle.write(pcm, 3, 5))
        assertNear(listOf(500, 500, 500, 500), delegate.handle.writes.flatMap { it.samples16() })
    }

    @Test
    fun aSplit24BitFrameIsReducedOnceItIsWhole() {
        val handle = GainSink(delegate, gain, reduceTo16Bit = { true }).open(SinkFormat(48000, 2, 24))
        val pcm24 = byteArrayOf(0x00, 0x10, 0x00, 0x00, 0xf0.toByte(), 0xff.toByte(), 0x00, 0x20, 0x00, 0x00, 0xe0.toByte(), 0xff.toByte())
        assertEquals(9, handle.write(pcm24, 0, 9))
        assertEquals(3, handle.write(pcm24, 9, 3))
        assertNear(listOf(16, -16, 32, -32), delegate.handle.writes.flatMap { it.samples16() })
    }

    @Test
    fun aFlushDropsAHalfWrittenFrame() {
        val handle = sink.open(SinkFormat(48000, 2, 16))
        handle.write(byteArrayOf(9, 9), 0, 2)
        handle.flush()
        val pcm = byteArrayOf(1, 2, 3, 4)
        handle.write(pcm, 0, 4)
        assertEquals(pcm.toList(), delegate.handle.writes.single().bytes)
    }

    @Test
    fun writingAllocatesNothingPerBuffer() {
        val threads = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        val quiet = object : AudioSink {
            override fun open(format: SinkFormat): SinkHandle = DiscardingHandle()
        }
        val chunk = ByteArray(48 * 2 * 3 * 25) { it.toByte() }
        val cases = listOf(
            GainSink(quiet, MutableStateFlow(0.5f), reduceTo16Bit = { true }).open(SinkFormat(48000, 2, 24)),
            GainSink(quiet, MutableStateFlow(0.5f)).open(SinkFormat(48000, 2, 24)),
            GainSink(quiet, MutableStateFlow(0.5f)).open(SinkFormat(48000, 2, 16)),
        )
        cases.forEach { handle -> repeat(200) { handle.write(chunk, 0, chunk.size) } }
        val before = threads.currentThreadAllocatedBytes
        cases.forEach { handle -> repeat(2_000) { handle.write(chunk, 0, chunk.size) } }
        val allocated = threads.currentThreadAllocatedBytes - before
        assertTrue(allocated < 64 * 1024, "allocated $allocated bytes over 6000 writes")
    }

    @Test
    fun compressedOrUnknownFormatsAreNotTouched() {
        gain.value = 0.5f
        assertSame(delegate.handle, sink.open(SinkFormat(48000, 2, 16, codec = AudioCodec.FLAC)))
        assertSame(delegate.handle, sink.open(SinkFormat(48000, 2, 32)))
    }
}
