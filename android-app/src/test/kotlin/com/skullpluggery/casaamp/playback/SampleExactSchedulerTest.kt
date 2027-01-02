package com.skullpluggery.casaamp.playback

import io.music_assistant.sendspin.api.AudioSink
import io.music_assistant.sendspin.api.MonotonicClock
import io.music_assistant.sendspin.api.SinkEvent
import io.music_assistant.sendspin.api.SinkFormat
import io.music_assistant.sendspin.api.SinkHandle
import io.music_assistant.sendspin.api.SinkPosition
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val RATE = 8_000
private const val FRAME = 4
private const val CHUNK_MS = 20
private const val CHUNK_FRAMES = RATE * CHUNK_MS / 1_000
private const val AHEAD_MS = 2_000L

/* An output whose own clock is `ppm` off. It keeps all that it is given. */
private class SkewedOutput(private val format: SinkFormat, private val ppm: Int, private val nowMs: () -> Long) : SinkHandle {
    override val events = emptyFlow<SinkEvent>()
    override val latencyMicros: Long? = null
    val taken = ByteArrayOutputStream()
    var unplayedMs: Long? = null
    private var startedAt: Long? = null

    override fun write(pcm: ByteArray, offset: Int, length: Int): Int {
        startedAt = startedAt ?: nowMs()
        taken.write(pcm, offset, length)
        return length
    }

    override fun position(): SinkPosition {
        val played = startedAt?.let { (nowMs() - it) * format.sampleRate * (1_000_000L + ppm) / 1_000_000_000 } ?: 0
        return SinkPosition(minOf(played, (taken.size() / FRAME).toLong()), nowMs() * 1_000)
    }

    override fun pause() = Unit
    override fun resume() = Unit
    override fun flush() = Unit
    override fun underrunCount() = 0
    override fun close() {
        unplayedMs = (taken.size() / FRAME - position().framesPlayed) * 1_000 / format.sampleRate
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SampleExactSchedulerTest {
    private val outputs = mutableListOf<SkewedOutput>()
    private val sent = ByteArrayOutputStream()
    private var chunk = 0

    private fun TestScope.playing(ppm: Int): ModulePipeline {
        val sink = object : AudioSink {
            override fun open(format: SinkFormat): SinkHandle = SkewedOutput(format, ppm) { testScheduler.currentTime }.also { outputs += it }
        }
        return ModulePipeline(sink, PlainPcm, MonotonicClock { testScheduler.currentTime * 1_000 }).also { pipeline ->
            backgroundScope.launch { suspendCoroutineUninterceptedOrReturn<Unit> { pipeline.run(it) } }
            runCurrent()
            pipeline.start(RATE)
        }
    }

    /* A slow wave, so a sample that is altered differs, and none is silent. */
    private fun wave(frame: Int): ByteArray {
        val left = 12_000 + frame * 7_919 % 8_000
        val right = -left
        return byteArrayOf(left.toByte(), (left shr 8).toByte(), right.toByte(), (right shr 8).toByte())
    }

    private suspend fun TestScope.stream(pipeline: ModulePipeline, seconds: Int) = repeat(seconds * 1_000 / CHUNK_MS) {
        val pcm = ByteArray(CHUNK_FRAMES * FRAME)
        repeat(CHUNK_FRAMES) { wave(chunk * CHUNK_FRAMES + it).copyInto(pcm, it * FRAME) }
        sent.write(pcm)
        pipeline.receive((chunk * CHUNK_MS + AHEAD_MS) * 1_000, pcm)
        chunk++
        delay(CHUNK_MS.toLong())
    }

    @Test
    fun inAGroupTheSamplesAreKeptInTimeAsEver() = runTest {
        stream(playing(ppm = 300), seconds = 60)
        val pcm = outputs.single().taken.toByteArray()
        assertEquals(2_008_681_780L to 1_926_896, CRC32().apply { update(pcm) }.value to pcm.size)
    }

    private val taken get() = outputs.single().taken.toByteArray()

    private val silence get() = taken.size - sent.size()

    /* All that was sent, as it was sent, after the silence that puts the start in time. */
    private fun assertExact() {
        assertTrue(silence in 0..AHEAD_MS.toInt() * RATE / 1_000 * FRAME, "$silence bytes more than were sent")
        assertTrue(taken.copyOf(silence).all { it == 0.toByte() })
        assertContentEquals(sent.toByteArray(), taken.copyOfRange(silence, taken.size))
    }

    @Test
    fun aloneEverySampleGoesOutAsItWasSent() = listOf(-400, 0, 400).forEach { ppm ->
        outputs.clear()
        sent.reset()
        chunk = 0
        runTest {
            val pipeline = playing(ppm)
            pipeline.setAlone(true)
            stream(pipeline, seconds = 600)
            assertFalse(pipeline.isAdjusted)
            assertExact()
        }
    }

    @Test
    fun aloneALongDriftIsTakenBackGentlyAndTheSamplesAreThenLeftAloneAgain() = listOf(-1_000, 1_000).forEach { ppm ->
        outputs.clear()
        sent.reset()
        chunk = 0
        runTest {
            val pipeline = playing(ppm)
            pipeline.setAlone(true)
            stream(pipeline, seconds = 290)
            assertFalse(pipeline.isAdjusted)
            assertExact()
            stream(pipeline, seconds = 60)
            assertTrue(pipeline.isAdjusted)
            stream(pipeline, seconds = 330)
            assertFalse(pipeline.isAdjusted)
            val cutOrPadded = abs(taken.size - silenceAtStart() - sent.size()) / FRAME * 1_000 / RATE
            assertTrue(cutOrPadded in 295..1_000, "$cutOrPadded ms were taken back")
            assertFalse(taken.drop(silenceAtStart()).chunked(FRAME * 8).any { part -> part.all { it == 0.toByte() } }, "no silence in between")
            val lastMinute = 60 * RATE * FRAME
            assertContentEquals(sent.toByteArray().takeLast(lastMinute), taken.takeLast(lastMinute))
        }
    }

    private fun silenceAtStart() = taken.indexOfFirst { it != 0.toByte() }

    @Test
    fun whoJoinsIsInTimeAfterOneStepAndWhoStaysAloneIsExactAgain() = runTest {
        val pipeline = playing(ppm = 1_000)
        pipeline.setAlone(true)
        stream(pipeline, seconds = 200)
        assertExact()
        val before = taken.size
        pipeline.setAlone(false)
        stream(pipeline, seconds = 1)
        assertTrue(pipeline.isAdjusted)
        val step = (taken.size - before) / FRAME * 1_000 / RATE - 1_000
        assertTrue(step in 190..210, "a step of $step ms")
        stream(pipeline, seconds = 20)
        pipeline.setAlone(true)
        stream(pipeline, seconds = 20)
        assertFalse(pipeline.isAdjusted)
        val last = 15 * RATE * FRAME
        assertContentEquals(sent.toByteArray().takeLast(last), taken.takeLast(last))
    }

    /* The new rate is the same here, as only what happens to the old output matters. */
    @Test
    fun aloneAnOutputThatLagsPlaysItsLastSamplesBeforeTheNextFormatOpens() = runTest {
        val pipeline = playing(ppm = -1_000)
        pipeline.setAlone(true)
        stream(pipeline, seconds = 200)
        pipeline.changeFormat(2 * RATE)
        stream(pipeline, seconds = 10)
        assertEquals(2, outputs.size)
        assertTrue(outputs.first().unplayedMs!! <= 1, "${outputs.first().unplayedMs} ms cut")
    }

    @Test
    fun inAGroupTheAdjustingIsTold() = runTest {
        val pipeline = playing(ppm = 300)
        stream(pipeline, seconds = 30)
        assertTrue(pipeline.isAdjusted)
    }
}
