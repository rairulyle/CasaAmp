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
import kotlinx.coroutines.yield
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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
    override fun underrunCount() = 2
    override fun close() { closed = true }
}

@OptIn(ExperimentalCoroutinesApi::class)
class GroupSinkTest {
    private val outputs = mutableListOf<Output>()
    private val grouped = MutableStateFlow(true)
    private var wanted = true
    private var failOpen = false
    private var refuseFocus = false
    private var resumable: Boolean? = null
    private val playsAskedHere = MutableStateFlow(0)
    private val silent = MutableStateFlow(false)
    private val seen = mutableListOf<SinkEvent>()
    private val sink = GroupSink(
        delegate = object : AudioSink {
            override fun open(format: SinkFormat): SinkHandle = if (failOpen) error("no output") else {
                resumable = if (refuseFocus) false else null
                Output(format).also { outputs += it }
            }
        },
        resumable = { resumable },
        grouped = grouped,
        playsAskedHere = playsAskedHere,
        wanted = { wanted },
        silent = silent,
    )

    private fun TestScope.opened(format: SinkFormat = cd): SinkHandle = sink.open(format).also { handle ->
        backgroundScope.launch { handle.events.collect { seen += it } }
    }

    private fun SinkHandle.play() = write(block, 0, block.size)

    private fun Output.lose(forGood: Boolean = false) {
        resumable = !forGood
        events.tryEmit(SinkEvent.FocusLost)
    }

    private fun Output.regain() {
        resumable = null
        events.tryEmit(SinkEvent.FocusRegained)
    }

    private fun SinkHandle.end() {
        pause()
        flush()
    }

    private fun heard() = outputs.last().frames

    private fun test(body: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher()) { body() }

    @Test
    fun aloneEverythingPassesThrough() = test {
        grouped.value = false
        val handle = opened()
        handle.play()
        assertEquals(BLOCK_FRAMES, handle.position()?.framesPlayed)
        outputs.single().lose()
        outputs.single().regain()
        assertEquals(listOf(SinkEvent.FocusLost, SinkEvent.FocusRegained), seen)
        assertFalse(silent.value)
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

    private fun aStreamStartedElsewhereStaysSilent(forGood: Boolean) = test {
        val handle = opened()
        outputs.single().lose(forGood)
        handle.end()
        handle.close()
        opened().play()
        assertEquals(1, outputs.size)
        assertFalse(outputs.single().closed)
        assertTrue(silent.value)
    }

    @Test
    fun aStreamStartedElsewhereStaysSilentDuringATemporaryInterruption() = aStreamStartedElsewhereStaysSilent(forGood = false)

    @Test
    fun aStreamStartedElsewhereStaysSilentAfterALastingLoss() = aStreamStartedElsewhereStaysSilent(forGood = true)

    @Test
    fun afterALastingLossMusicAskedForHereIsHeard() = test {
        val handle = opened()
        outputs.single().lose(forGood = true)
        handle.end()
        handle.close()
        playsAskedHere.value++
        opened().play()
        assertEquals(2, outputs.size)
        assertEquals(BLOCK_FRAMES, heard())
        assertFalse(silent.value)
    }

    @Test
    fun aPlayAskedForHereDoesNotTalkOverATemporaryInterruptionNorALaterLastingOne() = test {
        val handle = opened()
        outputs.single().lose()
        playsAskedHere.value++
        handle.play()
        assertEquals(1, outputs.size)
        resumable = false
        handle.play()
        assertEquals(1, outputs.size)
        playsAskedHere.value++
        handle.play()
        assertEquals(2, outputs.size)
    }

    @Test
    fun aRefusedFocusIsSilentInAGroupAndPlaysAloneAsBefore() = test {
        refuseFocus = true
        val handle = opened()
        handle.play()
        assertEquals(0, outputs.single().frames)
        assertTrue(silent.value)
        grouped.value = false
        handle.end()
        handle.close()
        opened().play()
        assertEquals(BLOCK_FRAMES, heard())
    }

    @Test
    fun aRegainMissedDuringAFormatChangeIsStillFoundOut() = test {
        val first = sink.open(cd)
        val listening = backgroundScope.launch { first.events.collect { seen += it } }
        outputs.single().lose()
        listening.cancel()
        first.close()
        outputs.single().regain()
        opened(dvd).play()
        assertEquals(emptyList(), seen)
        assertEquals(BLOCK_FRAMES, heard())
        assertEquals(dvd, outputs.last().format)
    }

    @Test
    fun theLossIsPassedOnWhenTheOthersLeave() = test {
        val handle = opened()
        outputs.single().lose()
        grouped.value = false
        assertEquals(listOf(SinkEvent.FocusLost), seen)
        assertFalse(silent.value)
        playsAskedHere.value++
        handle.play()
        outputs.single().regain()
        handle.play()
        assertEquals(1, outputs.size)
        assertEquals(listOf(SinkEvent.FocusLost, SinkEvent.FocusRegained), seen)
        handle.close()
        opened().play()
        assertEquals(2, outputs.size)
    }

    /* The module writes on the thread that hands it the events, so a chunk can come between the two. */
    @Test
    fun nothingIsHeardBetweenTheOthersLeavingAndTheModuleHearingOfIt() = runTest(StandardTestDispatcher()) {
        val handle = opened()
        runCurrent()
        outputs.single().lose(forGood = true)
        runCurrent()
        grouped.value = false
        backgroundScope.launch {
            repeat(20) {
                handle.play()
                yield()
            }
        }
        runCurrent()
        assertEquals(listOf(SinkEvent.FocusLost), seen)
        assertEquals(1, outputs.size)
        assertEquals(0, outputs.single().frames)
    }

    @Test
    fun aLossNotYetHeardOfAlreadySilences() = runTest(StandardTestDispatcher()) {
        val handle = opened()
        runCurrent()
        outputs.single().lose()
        handle.play()
        assertEquals(0, outputs.single().frames)
        runCurrent()
        assertEquals(emptyList(), seen)
        outputs.single().regain()
        outputs.single().lose()
        runCurrent()
        handle.play()
        assertEquals(1, outputs.size)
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
    fun anOutputThatIsStillBusyIsTriedAgainAfterASecond() = test {
        val handle = opened()
        outputs.single().lose()
        outputs.single().regain()
        failOpen = true
        assertEquals(block.size, handle.play())
        failOpen = false
        assertEquals(block.size, handle.play())
        assertEquals(1, outputs.size)
        assertTrue(silent.value)
        repeat(cd.sampleRate / BLOCK_FRAMES.toInt()) { handle.play() }
        assertEquals(2, outputs.size)
        assertFalse(silent.value)
        assertEquals(4, handle.underrunCount())
    }

    @Test
    fun aloneAnOutputThatCannotReopenIsReportedDead() = test {
        val handle = opened()
        outputs.single().lose()
        outputs.single().regain()
        failOpen = true
        grouped.value = false
        assertEquals(-1, handle.play())
        assertFalse(silent.value)
    }

    @Test
    fun anOutputThatCannotOpenAloneAfterASilentStreamIsNotSilent() = test {
        val handle = sink.open(cd)
        val listening = backgroundScope.launch { handle.events.collect { seen += it } }
        outputs.single().lose(forGood = true)
        handle.end()
        listening.cancel()
        handle.close()
        assertTrue(silent.value)
        grouped.value = false
        failOpen = true
        assertFailsWith<IllegalStateException> { sink.open(cd) }
        assertFalse(silent.value)
    }
}
