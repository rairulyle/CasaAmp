package com.skullpluggery.casaamp.playback

import io.music_assistant.sendspin.api.AudioCodec
import io.music_assistant.sendspin.api.AudioDecoder
import io.music_assistant.sendspin.api.AudioFormatSpec
import io.music_assistant.sendspin.api.AudioSink
import io.music_assistant.sendspin.api.DecoderFactory
import io.music_assistant.sendspin.api.MonotonicClock
import io.music_assistant.sendspin.api.SinkEvent
import io.music_assistant.sendspin.api.SinkFormat
import io.music_assistant.sendspin.api.SinkHandle
import io.music_assistant.sendspin.api.SinkPosition
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val CHUNK_MS = 20L
private const val SENT_AHEAD_MS = 200L
private const val IN_TIME_MS = 5L
private const val MICROS_PER_MS = 1_000L

private const val BYTES_PER_FRAME = 4
private const val CD = 44_100
private const val DVD = 48_000
private const val FOCUS_LOST = "FocusLost"

internal object PlainPcm : DecoderFactory {
    override fun supports(codec: AudioCodec) = codec == AudioCodec.PCM

    override fun create(codec: AudioCodec) = object : AudioDecoder {
        override var outputBitDepth = 0
        override val outputCodec = AudioCodec.PCM

        override fun configure(format: AudioFormatSpec, codecHeader: ByteArray?) {
            outputBitDepth = format.bitDepth
        }

        override fun decode(input: ByteArray, offset: Int, length: Int) = input.copyOfRange(offset, offset + length)
        override fun reset() = Unit
        override fun release() = Unit
    }
}

/* Music heard at `atMs`; `chunk` is the number every byte of that chunk holds. */
private data class Heard(val chunk: Int, val atMs: Long)

/* Plays at the rate of its format from its first write on, as an output does. */
private class TimedOutput(val format: SinkFormat, private val nowMs: () -> Long) : SinkHandle {
    override val events = MutableSharedFlow<SinkEvent>(extraBufferCapacity = 8)
    override val latencyMicros: Long? = null
    val heard = mutableListOf<Heard>()
    var paused = false
    var closed = false
    private var startedAt: Long? = null
    private var written = 0L

    override fun write(pcm: ByteArray, offset: Int, length: Int): Int {
        val start = startedAt ?: nowMs().also { startedAt = it }
        val chunk = pcm[offset].toInt()
        if (chunk != 0) heard += Heard(chunk, start + written * 1_000 / format.sampleRate)
        written += length / format.bytesPerFrame
        return length
    }

    override fun position(): SinkPosition {
        val sinceStart = startedAt?.let { nowMs() - it } ?: 0
        return SinkPosition(minOf(written, sinceStart * format.sampleRate / 1_000), nowMs() * MICROS_PER_MS)
    }

    override fun pause() { paused = true }
    override fun resume() { paused = false }
    override fun flush() {
        startedAt = null
        written = 0
    }
    override fun underrunCount() = 0
    override fun close() { closed = true }
}

@OptIn(ExperimentalCoroutinesApi::class)
class GroupSinkSchedulerTest {
    private val outputs = mutableListOf<TimedOutput>()
    private val events = mutableListOf<String>()
    private val grouped = MutableStateFlow(true)
    private val playsAskedHere = MutableStateFlow(0)
    private val silent = MutableStateFlow(false)
    private var resumable: Boolean? = null
    private var chunksSent = 0
    private val dueAt = mutableMapOf<Int, Long>()

    private fun TestScope.runningPipeline(): ModulePipeline {
        val clock = MonotonicClock { testScheduler.currentTime * MICROS_PER_MS }
        val sink = GroupSink(
            delegate = object : AudioSink {
                override fun open(format: SinkFormat): SinkHandle {
                    resumable = null
                    return TimedOutput(format) { testScheduler.currentTime }.also { outputs += it }
                }
            },
            resumable = { resumable },
            grouped = grouped,
            playsAskedHere = playsAskedHere,
            wanted = { true },
            silent = silent,
        )
        return ModulePipeline(sink, PlainPcm, clock).also { pipeline ->
            backgroundScope.launch { pipeline.events().collect { events += it.toString() } }
            backgroundScope.launch { suspendCoroutineUninterceptedOrReturn<Unit> { pipeline.run(it) } }
            runCurrent()
        }
    }

    private suspend fun TestScope.receive(pipeline: ModulePipeline, sampleRate: Int, chunks: Int) = repeat(chunks) {
        val chunk = ++chunksSent
        val due = testScheduler.currentTime + SENT_AHEAD_MS
        dueAt[chunk] = due
        val bytes = (sampleRate * CHUNK_MS / 1_000).toInt() * BYTES_PER_FRAME
        pipeline.receive(due * MICROS_PER_MS, ByteArray(bytes) { chunk.toByte() })
        delay(CHUNK_MS)
    }

    private fun TestScope.lose(forGood: Boolean = false) {
        resumable = !forGood
        outputs.last().events.tryEmit(SinkEvent.FocusLost)
        runCurrent()
    }

    private fun TestScope.regain() {
        resumable = null
        outputs.last().events.tryEmit(SinkEvent.FocusRegained)
        runCurrent()
    }

    private fun assertInTime(output: TimedOutput) {
        assertTrue(output.heard.isNotEmpty(), "nothing was heard")
        output.heard.forEach {
            assertTrue(abs(it.atMs - dueAt.getValue(it.chunk)) <= IN_TIME_MS, "$it was due at ${dueAt[it.chunk]}")
        }
        assertEquals(output.heard.map { it.chunk }, (output.heard.first().chunk..output.heard.last().chunk).toList())
    }

    @Test
    fun aGroupedDeviceIsStillInTimeWhenItsSoundComesBack() = runTest {
        val pipeline = runningPipeline()
        pipeline.start(CD)
        receive(pipeline, CD, 20)
        lose()
        val heardBefore = outputs.single().heard.size
        receive(pipeline, CD, 25)
        assertTrue(silent.value)
        assertTrue(outputs.single().paused)
        assertEquals(heardBefore, outputs.single().heard.size)

        val regainedAt = testScheduler.currentTime
        regain()
        receive(pipeline, CD, 25)
        advanceTimeBy(SENT_AHEAD_MS)
        assertFalse(silent.value)
        assertEquals(2, outputs.size)
        outputs.forEach(::assertInTime)
        assertTrue(outputs.last().heard.first().atMs in regainedAt..regainedAt + 2 * CHUNK_MS)
        assertEquals(chunksSent, outputs.last().heard.last().chunk)
        assertTrue(pipeline.isPlaying)
        assertFalse(FOCUS_LOST in events)
    }

    @Test
    fun aloneALostFocusEndsTheStream() = runTest {
        grouped.value = false
        val pipeline = runningPipeline()
        pipeline.start(CD)
        receive(pipeline, CD, 20)
        lose()
        assertFalse(pipeline.isPlaying)
        assertEquals(listOf("Started", FOCUS_LOST), events)
    }

    @Test
    fun whenTheOthersLeaveASilentStreamEndsAndTheNextOneIsHeard() = runTest {
        val pipeline = runningPipeline()
        pipeline.start(CD)
        receive(pipeline, CD, 20)
        lose(forGood = true)
        receive(pipeline, CD, 10)
        val heardBefore = outputs.single().heard.size
        grouped.value = false
        runCurrent()
        receive(pipeline, CD, 10)
        assertFalse(pipeline.isPlaying)
        assertEquals(1, events.count { it == FOCUS_LOST })
        assertEquals(heardBefore, outputs.single().heard.size)

        pipeline.start(CD)
        receive(pipeline, CD, 20)
        assertEquals(2, outputs.size)
        assertInTime(outputs.last())
        assertFalse(silent.value)
    }

    @Test
    fun aSkipWhileSilentStaysSilentUntilTheFocusIsBack() = runTest {
        val pipeline = runningPipeline()
        pipeline.start(CD)
        receive(pipeline, CD, 20)
        lose()
        pipeline.clear()
        receive(pipeline, CD, 20)
        assertEquals(1, outputs.size)
        assertTrue(outputs.single().paused)
        assertTrue(silent.value)
        regain()
        receive(pipeline, CD, 20)
        assertEquals(2, outputs.size)
        assertInTime(outputs.last())
        assertFalse(FOCUS_LOST in events)
    }

    @Test
    fun aStreamTheOthersStartAfterALastingLossIsHeardOnlyOnceAskedForHere() = runTest {
        val pipeline = runningPipeline()
        pipeline.start(CD)
        receive(pipeline, CD, 20)
        lose(forGood = true)
        pipeline.end()
        runCurrent()
        pipeline.start(CD)
        receive(pipeline, CD, 20)
        assertEquals(1, outputs.size)
        assertTrue(silent.value)
        playsAskedHere.value++
        receive(pipeline, CD, 20)
        assertEquals(2, outputs.size)
        assertInTime(outputs.last())
        assertFalse(silent.value)
    }

    @Test
    fun aFormatChangeWhileSilentIsHeardInTheNewFormat() = runTest {
        val pipeline = runningPipeline()
        pipeline.start(CD)
        receive(pipeline, CD, 20)
        lose()
        pipeline.changeFormat(DVD)
        receive(pipeline, DVD, 20)
        assertEquals(1, outputs.size)
        assertTrue(silent.value)
        regain()
        receive(pipeline, DVD, 20)
        assertEquals(2, outputs.size)
        assertEquals(DVD, outputs.last().format.sampleRate)
        assertInTime(outputs.last())
        assertFalse(FOCUS_LOST in events)
    }
}
