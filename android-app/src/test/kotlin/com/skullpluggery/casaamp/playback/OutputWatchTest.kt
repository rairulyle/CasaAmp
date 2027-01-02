package com.skullpluggery.casaamp.playback

import com.skullpluggery.casaamp.core.diagnostics.LogRing
import io.music_assistant.sendspin.api.AudioCodec
import io.music_assistant.sendspin.api.AudioDecoder
import io.music_assistant.sendspin.api.AudioSink
import io.music_assistant.sendspin.api.DecoderFactory
import io.music_assistant.sendspin.api.MonotonicClock
import io.music_assistant.sendspin.api.OutputStats
import io.music_assistant.sendspin.api.SinkEvent
import io.music_assistant.sendspin.api.SinkFormat
import io.music_assistant.sendspin.api.SinkHandle
import io.music_assistant.sendspin.api.SinkPosition
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val RATE = 192_000
private const val FRAME = 6
private const val BLOCK_MS = 20L
private const val BUFFER_MS = 200L

/* Holds 200 ms and has a write wait for room, as a device does. Time passes only while it waits or something is decoded. */
private class Device {
    var nowMs = 10_000L
    private var emptyAtMs = 0L
    private var framesTaken = 0L
    var underruns = 0
    val queuedMs get() = (emptyAtMs - nowMs).coerceAtLeast(0)

    val sink = object : AudioSink {
        override fun open(format: SinkFormat) = object : SinkHandle {
            override val events = emptyFlow<SinkEvent>()
            override val latencyMicros: Long? = null
            override val bufferFrames = (BUFFER_MS * RATE / 1_000).toInt()
            override fun write(pcm: ByteArray, offset: Int, length: Int): Int {
                if (framesTaken > 0 && emptyAtMs < nowMs) underruns++
                val ms = length / FRAME * 1_000L / RATE
                emptyAtMs = maxOf(emptyAtMs, nowMs) + ms
                framesTaken += length / FRAME
                nowMs = maxOf(nowMs, emptyAtMs - BUFFER_MS)
                return length
            }
            override fun position() = SinkPosition(framesTaken - queuedMs * RATE / 1_000, nowMs * 1_000)
            override fun underrunCount() = underruns
            override fun pause() = Unit
            override fun resume() = Unit
            override fun flush() = Unit
            override fun close() = Unit
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class OutputWatchTest {
    private val device = Device()
    private val told = mutableListOf<OutputStats>()
    private var block = 0
    private var decodeMs: (Int) -> Long = { 1 }
    private var decodes: (Int) -> Boolean = { true }

    private val decoders = object : DecoderFactory by PlainPcm {
        override fun create(codec: AudioCodec) = object : AudioDecoder by PlainPcm.create(codec) {
            private var at = 0
            override val name = "c2.android.flac.decoder"
            override fun decode(input: ByteArray, offset: Int, length: Int): ByteArray {
                device.nowMs += decodeMs(at)
                return if (decodes(at++)) input.copyOfRange(offset, offset + length) else ByteArray(0)
            }
        }
    }

    private fun TestScope.play(seconds: Int, isMissing: (Int) -> Boolean = { false }): OutputStats {
        val pipeline = ModulePipeline(device.sink, decoders, MonotonicClock { device.nowMs * 1_000 }) { told += it }
        pipeline.setAlone(true)
        backgroundScope.launch { suspendCoroutineUninterceptedOrReturn<Unit> { pipeline.run(it) } }
        runCurrent()
        pipeline.start(RATE, 24)
        val startsAt = device.nowMs
        repeat((seconds * 1_000 / BLOCK_MS).toInt()) {
            val at = block++
            if (!isMissing(at)) pipeline.receive((startsAt + at * BLOCK_MS) * 1_000, ByteArray((RATE * BLOCK_MS / 1_000).toInt() * FRAME))
            runCurrent()
        }
        pipeline.clear()
        runCurrent()
        return told.last()
    }

    private fun rows(stats: OutputStats) = rowsOf(stats).associate { it.label to it.value }

    @Test
    fun whatGoesOutWithoutTroubleSaysSo() = runTest {
        val stats = play(seconds = 12)
        assertTrue(stats.isOver)
        assertEquals(
            mapOf(
                "Sound went out" to "192000 Hz 24 bit for 12 s, over",
                "Output buffer" to "38400 frames (200 ms), least 199 ms, usually 199 ms",
                "Underruns" to "0",
                "Received ahead" to "least 20 ms, usually 20 ms",
                "Decoding" to "c2 android flac decoder, 5% of the time, longest 1 ms",
                "Longest wait between writes" to "1 ms",
                "Lost or altered" to "nothing",
                "Against the server's time" to "in time at first, in time at last",
            ),
            rows(stats),
        )
        assertTrue(told.size in 11..13, "one a second, not one a block: ${told.size}")
    }

    @Test
    fun aDecoderThatStallsLongerThanTheBufferLastsIsTellable() = runTest {
        decodeMs = { if (it == 200) 260 else 1 }
        val stats = play(seconds = 12)
        assertEquals("1", rows(stats)["Underruns"])
        assertEquals(260_000, stats.longestDecodeMicros)
        assertEquals(260_000, stats.longestPauseMicros)
        assertEquals(0, stats.sinkLeft?.leastMicros)
        assertEquals("nothing", rows(stats)["Lost or altered"])
    }

    @Test
    fun aBlockThatNeverCameAndOneThatDidNotDecodeAreCounted() = runTest {
        decodes = { it != 300 }
        val stats = play(seconds = 12) { it == 200 }
        assertEquals("2 breaks of up to 20 ms, 1 block not decoded", rows(stats)["Lost or altered"])
    }

    @Test
    fun anUnderrunThatACutBringsIsToldFromTheOneBeforeIt() = runTest {
        decodeMs = { if (it == 200) 750 else if (it in 201..260) 15 else 1 }
        val stats = play(seconds = 12)
        assertTrue(stats.cutMicros > 500_000)
        assertEquals("2 (1 during a cut)", rows(stats)["Underruns"])
    }

    @Test
    fun anotherKindOfTroubleIsLoggedAtOnce() = runTest {
        decodeMs = { if (it == 200) 260 else 1 }
        decodes = { it != 300 }
        play(seconds = 9)
        val logged = told.flatMap(OutputLines()::of).drop(1).dropLast(1)
        assertEquals(listOf("after 5 s: 1 underrun", "after 6 s: 1 underrun, 1 break of up to 20 ms, 1 block not decoded"), logged)
    }

    @Test
    fun theLogHasALineAtTheStartOneForNewTroubleAtMostEveryTenSecondsAndOneAtTheEnd() = runTest {
        val lines = OutputLines()
        decodeMs = { if (it in listOf(100, 200, 900)) 260 else 1 }
        play(seconds = 30)
        val logged = told.flatMap(lines::of)
        assertEquals("goes out: 192000 Hz 24 bit, buffer 38400 frames (200 ms), decoder c2 android flac decoder", logged.first())
        assertEquals(listOf("1 underrun", "2 underruns", "3 underruns"), logged.drop(1).dropLast(1).map { it.substringAfter(": ") })
        assertTrue(logged.last().startsWith("sound went out: 192000 Hz 24 bit for 30 s, over; output buffer: "))
        assertFalse(lines.of(told.first().copy(isOver = false)).isEmpty(), "the next stretch starts anew")
    }

    @Test
    fun theLogKeepsTheLinesAsTheyAre() = runTest {
        val stats = play(seconds = 2)
        val ring = LogRing { 0 }
        val lines = OutputLines().of(stats)
        lines.forEach { ring.add("Sound", it) }
        assertEquals(lines, ring.lines.value.map { it.message })
    }
}
