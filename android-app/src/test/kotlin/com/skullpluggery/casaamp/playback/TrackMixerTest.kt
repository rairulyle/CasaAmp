package com.skullpluggery.casaamp.playback

import com.skullpluggery.casaamp.core.audio.MixerFormat
import com.skullpluggery.casaamp.core.audio.RunningMixer
import io.music_assistant.sendspin.api.AudioSink
import io.music_assistant.sendspin.api.SinkEvent
import io.music_assistant.sendspin.api.SinkFormat
import io.music_assistant.sendspin.api.SinkHandle
import io.music_assistant.sendspin.api.SinkPosition
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame

private const val DAC = 7
private val cd = SinkFormat(44_100, 2, 16)
private val hiRes = SinkFormat(192_000, 2, 24)
private val formats = listOf(44_100, 48_000, 192_000).flatMap { listOf(MixerFormat(it, 16), MixerFormat(it, 32)) }

private class FakeControl(val calls: MutableList<String>) : MixerControl {
    var dac: UsbDac? = UsbDac(DAC, formats)
    var quiet = false
    var setBy: String? = null
    var takes = true
    var ignores = false
    var throwsOn = setOf<String>()
    var rate = 48_000

    private fun <T> call(name: String, said: String = name, result: () -> T): T {
        if (name in throwsOn) throw SecurityException()
        calls += said
        return result()
    }

    override fun dac(): UsbDac? = if ("dac" in throwsOn) throw IllegalStateException() else dac
    override fun isQuiet(): Boolean = if ("isQuiet" in throwsOn) throw IllegalStateException() else quiet
    override fun isSet(dacId: Int): Boolean = if ("isSet" in throwsOn) throw IllegalStateException() else setBy != null
    override fun set(dacId: Int, format: MixerFormat) = call("set", "set ${format.sampleRate}/${format.bitDepth}") {
        if (takes && !ignores) rate = format.sampleRate
        if (takes) setBy = "us"
        takes
    }
    override fun clear(dacId: Int) = call("clear") {
        if (setBy == "us") {
            setBy = null
            rate = 48_000
        }
    }
    override fun actualRate(): Int? = if ("actualRate" in throwsOn) throw IllegalStateException() else rate
}

private object Track : SinkHandle {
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

@OptIn(ExperimentalCoroutinesApi::class)
class TrackMixerTest {
    private val calls = mutableListOf<String>()
    private val control = FakeControl(calls)
    private var failOpens = 0
    private val output = object : AudioSink {
        override fun open(format: SinkFormat): SinkHandle {
            calls += "open ${format.sampleRate}"
            if (failOpens-- > 0) error("no track")
            return Track
        }
    }

    private fun TestScope.mixer(system: MixerControl? = control) = TrackMixer(system, backgroundScope)

    /* The track is opened with the same format and handed on as it is. */
    private fun assertAsBefore(mixer: TrackMixer, vararg before: String) {
        assertSame(Track, MixerSink(output, mixer).open(hiRes))
        assertEquals(before.toList() + "open 192000", calls)
        assertEquals(emptyList(), mixer.offered())
        assertNull(mixer.running.value)
    }

    @Test
    fun anOlderAndroidPlaysAsBefore() = runTest { assertAsBefore(mixer(system = null)) }

    @Test
    fun withoutAUsbDacItPlaysAsBefore() = runTest {
        control.dac = null
        assertAsBefore(mixer())
    }

    @Test
    fun aDacWithoutFormatsPlaysAsBefore() = runTest {
        control.dac = UsbDac(DAC, emptyList())
        assertAsBefore(mixer())
    }

    @Test
    fun callsThatThrowPlayAsBefore() = runTest {
        control.throwsOn = setOf("dac")
        assertAsBefore(mixer())
        calls.clear()
        control.throwsOn = setOf("set", "clear")
        assertAsBefore(mixer())
    }

    @Test
    fun aTrackPlaysOnWhenWhatItWasSetToCannotBeCheckedOrCleared() = runTest {
        control.throwsOn = setOf("actualRate", "clear")
        val mixer = mixer()
        val sink = MixerSink(output, mixer)
        sink.open(hiRes).pause()
        advanceTimeBy(5_000)
        sink.open(hiRes)
        advanceTimeBy(5_000)
        assertNull(mixer.refusedBy.value)
        assertSame(Track, sink.open(SinkFormat(88_200, 2, 24)))
        assertEquals(listOf("set 192000/32", "open 192000", "set 192000/32", "open 192000", "open 88200"), calls)
        assertNull(mixer.running.value)
    }

    @Test
    fun aDacThatCannotBeTriedIsStillOffered() = runTest {
        control.quiet = true
        listOf("isQuiet", "isSet", "clear").forEach {
            control.throwsOn = setOf(it)
            assertEquals(formats, mixer().offered(), it)
        }
    }

    @Test
    fun aRefusalPlaysAsBefore() = runTest {
        control.takes = false
        assertAsBefore(mixer(), "set 192000/32", "clear")
    }

    @Test
    fun aRateTheDacDoesNotHavePlaysAsBeforeWithNothingLeftSet() = runTest {
        val sink = MixerSink(output, mixer())
        sink.open(cd)
        calls.clear()
        assertSame(Track, sink.open(SinkFormat(88_200, 2, 24)))
        assertSame(Track, sink.open(SinkFormat(44_100, 1, 16)))
        assertEquals(listOf("clear", "open 88200", "clear", "open 44100"), calls)
    }

    @Test
    fun whatWasSetBeforeTheAppWasLastStartedIsTakenBack() = runTest {
        control.setBy = "us"
        control.rate = 192_000
        MixerSink(output, mixer()).open(SinkFormat(88_200, 2, 24))
        assertEquals(48_000, control.rate)
        control.setBy = "us"
        control.quiet = true
        calls.clear()
        assertEquals(formats, mixer().offered())
        assertEquals(listOf("clear", "set 192000/16", "clear"), calls)
        assertNull(control.setBy)
    }

    @Test
    fun whatAnotherAppHasSetIsLeftAloneUntilMusicPlaysHere() = runTest {
        control.setBy = "another"
        control.quiet = true
        assertEquals(formats, mixer().offered())
        assertEquals("another", control.setBy)
        assertEquals(listOf("clear"), calls)
    }

    @Test
    fun theMixerFollowsEachTrackBeforeItOpens() = runTest {
        val mixer = mixer()
        val sink = MixerSink(output, mixer)
        sink.open(cd).close()
        assertEquals(RunningMixer(44_100, 16), mixer.running.value)
        sink.open(hiRes)
        assertEquals(RunningMixer(192_000, 32), mixer.running.value)
        advanceTimeBy(60_000)
        assertEquals(listOf("set 44100/16", "open 44100", "set 192000/32", "open 192000"), calls)
        assertNull(mixer.refusedBy.value)
        assertEquals(formats, mixer.offered())
    }

    @Test
    fun aSystemThatTakesTheFormatAndIgnoresItIsFoundOut() = runTest {
        control.ignores = true
        val mixer = mixer()
        val sink = MixerSink(output, mixer)
        sink.open(hiRes)
        advanceTimeBy(1_600)
        assertEquals(DAC, mixer.refusedBy.value)
        assertNull(mixer.running.value)
        assertEquals(emptyList(), mixer.offered())
        assertEquals(listOf("set 192000/32", "open 192000"), calls, "what plays is left alone")
        assertSame(Track, sink.open(cd))
        assertEquals(listOf("clear", "open 44100"), calls.drop(2))
    }

    @Test
    fun aPauseAtTheMomentOfTheCheckOnlyPutsItOff() = runTest {
        control.ignores = true
        val mixer = mixer()
        val handle = MixerSink(output, mixer).open(hiRes)
        advanceTimeBy(1_400)
        handle.pause()
        advanceTimeBy(200)
        handle.resume()
        assertNull(mixer.refusedBy.value)
        advanceTimeBy(1_600)
        assertEquals(DAC, mixer.refusedBy.value)
    }

    @Test
    fun aFreeDacIsTriedOnceWhenItIsPluggedIn() = runTest {
        control.quiet = true
        val mixer = mixer()
        assertEquals(formats, mixer.offered())
        mixer.offered()
        assertEquals(listOf("clear", "set 192000/16", "clear"), calls)
        mixer.unplugged(listOf(DAC))
        control.takes = false
        assertEquals(emptyList(), mixer.offered())
        assertEquals(DAC, mixer.refusedBy.value)
    }

    @Test
    fun aDacInUseIsNotTouchedUntilMusicPlaysHere() = runTest {
        assertEquals(formats, mixer().offered())
        assertEquals(emptyList(), calls)
    }

    @Test
    fun pluggingInAgainGivesARefusedDacAnotherChance() = runTest {
        control.takes = false
        val mixer = mixer()
        MixerSink(output, mixer).open(cd)
        mixer.unplugged(listOf(3))
        assertEquals(emptyList(), mixer.offered())
        mixer.unplugged(listOf(DAC))
        assertEquals(formats, mixer.offered())
    }

    @Test
    fun theMixerIsGivenBackOnceNothingPlaysAndSetAgainForTheSameTrack() = runTest {
        val mixer = mixer()
        val handle = MixerSink(output, mixer).open(cd)
        handle.pause()
        handle.resume()
        advanceTimeBy(5_000)
        handle.pause()
        advanceTimeBy(5_000)
        assertEquals(listOf("set 44100/16", "open 44100", "clear"), calls)
        assertEquals(RunningMixer(44_100, 16), mixer.running.value)
        handle.resume()
        assertEquals("set 44100/16", calls.last())
    }

    @Test
    fun aTrackThatCannotOpenIsOpenedAsBefore() = runTest {
        failOpens = 1
        val mixer = mixer()
        assertSame(Track, MixerSink(output, mixer).open(hiRes))
        assertEquals(listOf("set 192000/32", "open 192000", "clear", "open 192000"), calls)
        assertEquals(DAC, mixer.refusedBy.value)
        failOpens = 1
        assertFailsWith<IllegalStateException> { MixerSink(output, mixer).open(hiRes) }
    }
}
