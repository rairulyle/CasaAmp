package com.skullpluggery.casaamp.playback

import io.music_assistant.sendspin.api.AudioSink
import io.music_assistant.sendspin.api.SinkEvent
import io.music_assistant.sendspin.api.SinkFormat
import io.music_assistant.sendspin.api.SinkHandle
import io.music_assistant.sendspin.api.SinkPosition
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val cd = SinkFormat(44_100, 2, 16)
private val dvd = SinkFormat(48_000, 2, 16)
private val block = ByteArray(400)
private const val BLOCK_FRAMES = 100L

private class Output(val format: SinkFormat) : SinkHandle {
    override val events = MutableSharedFlow<SinkEvent>(extraBufferCapacity = 8)
    override val latencyMicros: Long? = null
    var frames = 0L
    var paused = false
    var closed = false

    override fun write(pcm: ByteArray, offset: Int, length: Int): Int {
        frames += length / format.bytesPerFrame
        return length
    }
    override fun pause() { paused = true }
    override fun resume() { paused = false }
    override fun flush() { frames = 0 }
    override fun position() = SinkPosition(frames, 0)
    override fun underrunCount() = 0
    override fun close() { closed = true }
}

@OptIn(ExperimentalCoroutinesApi::class)
class GroupSinkTest {
    private val outputs = mutableListOf<Output>()
    private val grouped = MutableStateFlow(true)
    private var wanted = true
    private var failOpen = false
    private val seen = mutableListOf<SinkEvent>()
    private val sink = GroupSink(
        delegate = object : AudioSink {
            override fun open(format: SinkFormat): SinkHandle = if (failOpen) error("no output") else Output(format).also { outputs += it }
        },
        grouped = grouped,
        wanted = { wanted },
    )

    private fun TestScope.opened(format: SinkFormat = cd): SinkHandle = sink.open(format).also { handle ->
        backgroundScope.launch { handle.events.collect { seen += it } }
    }

    private fun SinkHandle.play() = write(block, 0, block.size)

    private fun Output.lose() = events.tryEmit(SinkEvent.FocusLost)

    private fun Output.regain() = events.tryEmit(SinkEvent.FocusRegained)

    private fun test(body: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher()) { body() }

    @Test
    fun aloneEverythingPassesThrough() = test {
        grouped.value = false
        val handle = opened()
        handle.play()
        outputs.single().lose()
        outputs.single().regain()
        assertEquals(listOf(SinkEvent.FocusLost, SinkEvent.FocusRegained), seen)
        assertEquals(BLOCK_FRAMES, handle.position()?.framesPlayed)
        assertFalse(outputs.single().paused)
    }

    @Test
    fun groupedALossSilencesThisOutputWhileTheStreamGoesOn() = test {
        val handle = opened()
        handle.play()
        outputs.single().lose()
        assertEquals(emptyList(), seen)
        assertTrue(outputs.single().paused)
        assertEquals(block.size, handle.play())
        assertEquals(0, outputs.single().frames)
        assertNull(handle.position())
    }

    @Test
    fun aRegainedFocusPlaysOnAFreshOutputWithoutLosingCount() = test {
        val handle = opened()
        handle.play()
        outputs.single().lose()
        repeat(3) { handle.play() }
        outputs.single().regain()
        assertNull(handle.position())
        handle.play()
        assertEquals(2, outputs.size)
        assertTrue(outputs.first().closed)
        assertEquals(BLOCK_FRAMES, outputs.last().frames)
        assertEquals(5 * BLOCK_FRAMES, handle.position()?.framesPlayed)
        outputs.last().lose()
        assertTrue(outputs.last().paused)
        assertFalse(SinkEvent.FocusLost in seen)
    }

    @Test
    fun aFormatChangeWhileSilentAsksForNoFocusAndStillHearsItComeBack() = test {
        val first = opened()
        outputs.single().lose()
        first.close()
        val second = opened(dvd)
        second.play()
        assertEquals(1, outputs.size)
        assertFalse(outputs.single().closed)
        outputs.single().regain()
        second.play()
        assertTrue(outputs.first().closed)
        assertEquals(dvd, outputs.last().format)
        assertEquals(BLOCK_FRAMES, outputs.last().frames)
    }

    @Test
    fun aSkipWhileSilentStaysSilent() = test {
        val handle = opened()
        outputs.single().lose()
        handle.pause(); handle.flush(); handle.resume()
        handle.play()
        assertEquals(1, outputs.size)
        assertTrue(outputs.single().paused)
        handle.close()
        opened().play()
        assertEquals(1, outputs.size)
    }

    @Test
    fun aStreamStartedAfterAPauseIsHeard() = test {
        val handle = opened()
        outputs.single().lose()
        handle.pause(); handle.flush()
        handle.close()
        assertTrue(outputs.single().closed)
        opened().play()
        assertEquals(BLOCK_FRAMES, outputs.last().frames)
    }

    @Test
    fun theLossIsPassedOnWhenTheOthersLeave() = test {
        val handle = opened()
        outputs.single().lose()
        grouped.value = false
        assertEquals(listOf(SinkEvent.FocusLost), seen)
        outputs.single().regain()
        assertEquals(listOf(SinkEvent.FocusLost, SinkEvent.FocusRegained), seen)
        handle.close()
        opened().play()
        assertEquals(2, outputs.size)
    }

    @Test
    fun turnedOffWhileSilentLeavesNothingOpen() = test {
        val handle = opened()
        outputs.single().lose()
        wanted = false
        handle.close()
        assertTrue(outputs.single().closed)
        wanted = true
        opened().play()
        assertEquals(BLOCK_FRAMES, outputs.last().frames)
    }

    @Test
    fun anOutputThatCannotReopenIsReportedDead() = test {
        val handle = opened()
        outputs.single().lose()
        outputs.single().regain()
        failOpen = true
        assertEquals(-1, handle.play())
    }
}
