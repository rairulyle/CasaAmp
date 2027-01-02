package com.skullpluggery.casaamp.playback

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import co.touchlab.kermit.platformLogWriter
import com.skullpluggery.casaamp.core.audio.MixerFormat
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.RunningMixer
import io.music_assistant.sendspin.api.AudioSink
import io.music_assistant.sendspin.api.SinkEvent
import io.music_assistant.sendspin.api.SinkFormat
import io.music_assistant.sendspin.api.SinkHandle
import io.music_assistant.sendspin.api.SinkPosition
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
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
    var dac: UsbDac? = UsbDac(DAC, formats, "16 and 32 bit")
    var quiet = false
    var setBy: String? = null
    var takes = true
    var takesUpTo = Int.MAX_VALUE
    var throwsOn = setOf<String>()
    var rate = 48_000
    var afterSet: UsbDac? = null

    private fun <T> call(name: String, said: String = name, result: () -> T): T {
        if (name in throwsOn) throw SecurityException()
        calls += said
        return result()
    }

    override fun dac(): UsbDac? = if ("dac" in throwsOn) throw IllegalStateException() else dac
    override fun mediaRoute(): String = "BLUETOOTH"
    override fun isQuiet(): Boolean = if ("isQuiet" in throwsOn) throw IllegalStateException() else quiet
    override fun isSet(dacId: Int): Boolean = if ("isSet" in throwsOn) throw IllegalStateException() else setBy != null
    override fun set(dacId: Int, format: MixerFormat) = call("set", "set ${format.sampleRate}/${format.bitDepth}") {
        val taken = takes && format.sampleRate <= takesUpTo
        if (taken) rate = format.sampleRate
        if (taken) setBy = "us"
        afterSet?.let { dac = it }
        taken
    }
    override fun clear(dacId: Int) = call("clear") {
        if (setBy == "us") {
            setBy = null
            rate = 48_000
        }
    }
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
    private val highRates = MutableStateFlow(true)
    private var failOpens = 0
    private val output = object : AudioSink {
        override fun open(format: SinkFormat): SinkHandle {
            calls += "open ${format.sampleRate}"
            if (failOpens-- > 0) error("no track")
            return Track
        }
    }

    private fun TestScope.mixer(system: MixerControl? = control) = TrackMixer(system, highRates, backgroundScope)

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
        control.dac = UsbDac(DAC, emptyList(), "float only")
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
    fun aTrackPlaysOnWhenWhatItWasSetToCannotBeCleared() = runTest {
        control.throwsOn = setOf("clear")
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
    fun withHighRatesOffTheDacIsNeverSetAbove48000ToTryIt() = runTest {
        control.quiet = true
        control.takesUpTo = 48_000
        highRates.value = false
        val mixer = mixer()
        repeat(2) { assertEquals(formats, mixer.offered()) }
        assertEquals(listOf("clear", "set 48000/16", "clear"), calls)
        assertNull(mixer.refusedBy.value)
    }

    @Test
    fun aDacIsTriedAgainAtItsHighRatesBeforeTheyAreAskedFor() = runTest {
        control.quiet = true
        highRates.value = false
        val mixer = mixer()
        mixer.offered()
        calls.clear()
        highRates.value = true
        control.quiet = false
        assertEquals(false, mixer.takesHighRates(), "music plays, so it cannot be tried")
        assertEquals(emptyList(), calls)
        control.quiet = true
        repeat(2) { assertEquals(true, mixer.takesHighRates()) }
        assertEquals(listOf("clear", "set 192000/16", "clear"), calls)
        highRates.value = false
        mixer.offered()
        assertEquals(3, calls.size, "a lower rate needs no trial of its own")
    }

    @Test
    fun highRatesThatAreRefusedCostTheOthersOnlyWhileTheyAreOn() = runTest {
        control.quiet = true
        control.takesUpTo = 48_000
        highRates.value = false
        val mixer = mixer()
        mixer.offered()
        highRates.value = true
        assertEquals(false, mixer.takesHighRates())
        assertEquals(emptyList(), mixer.offered())
        highRates.value = false
        calls.clear()
        assertEquals(formats, mixer.offered())
        assertEquals(listOf("clear", "set 48000/16", "clear"), calls)
        assertNull(mixer.refusedBy.value)
    }

    @Test
    fun withHighRatesOffAHighRateStreamLeavesTheMixerAsItIs() = runTest {
        highRates.value = false
        val mixer = mixer()
        val sink = MixerSink(output, mixer)
        assertEquals("nothing set: high sample rates are switched off", linesOf { sink.open(hiRes) }.last())
        assertEquals(listOf("clear", "open 192000"), calls)
        assertNull(mixer.running.value)
        calls.clear()
        sink.open(cd)
        assertEquals(listOf("set 44100/16", "open 44100"), calls)
    }

    @Test
    fun switchingHighRatesOffWhileOnePlaysTakesItBackAtTheNextSeekOrSkip() = runTest {
        val mixer = mixer()
        val sink = MixerSink(output, mixer)
        val track = sink.open(hiRes)
        highRates.value = false
        assertEquals("us", control.setBy, "what plays goes on")
        track.pause()
        track.resume()
        assertNull(control.setBy)
        assertNull(mixer.running.value)
        highRates.value = true
        sink.open(hiRes)
        highRates.value = false
        sink.open(hiRes)
        assertNull(control.setBy)
    }

    @Test
    fun aHighRateLeftSetByTheLastVersionIsTakenBackWithHighRatesOff() = runTest {
        highRates.value = false
        control.setBy = "us"
        control.rate = 192_000
        MixerSink(output, mixer()).open(hiRes)
        assertEquals(48_000, control.rate)
        control.setBy = "us"
        control.rate = 192_000
        control.quiet = true
        calls.clear()
        mixer().offered()
        assertEquals(listOf("clear", "set 48000/16", "clear"), calls)
        assertEquals(48_000, control.rate)
    }

    @Test
    fun switchingHighRatesOffBringsARefusedDacBackByItself() = runTest {
        control.quiet = true
        control.takesUpTo = 48_000
        val mixer = mixer()
        val detector = OutputDetector({ OutputFormat(48_000, null, fromDevice = true, mixerFormats = mixer.offered()) }, backgroundScope, mixer.running, mixer.offerChanges)
        runCurrent()
        advanceTimeBy(1_000)
        assertEquals(emptyList(), detector.routed.value?.mixerFormats)
        highRates.value = false
        advanceTimeBy(1_000)
        assertEquals(formats, detector.routed.value?.mixerFormats)
    }

    @Test
    fun aTrialThatAnotherAppPreventsIsMadeUpFor() = runTest {
        control.quiet = true
        highRates.value = false
        val mixer = mixer()
        mixer.offered()
        highRates.value = true
        control.setBy = "another"
        assertEquals(false, mixer.takesHighRates())
        control.setBy = null
        calls.clear()
        assertEquals(true, mixer.takesHighRates())
        assertEquals(listOf("clear", "set 192000/16", "clear"), calls)
    }

    @Test
    fun aDacThatRefusesTheLowRatesTooStaysLeftAlone() = runTest {
        control.quiet = true
        control.takes = false
        highRates.value = false
        val mixer = mixer()
        repeat(3) { assertEquals(emptyList(), mixer.offered()) }
        assertEquals(listOf("clear", "set 48000/16"), calls)
    }

    @Test
    fun aPausedTracksMixerIsLetGoToTryTheHighRates() = runTest {
        control.quiet = true
        highRates.value = false
        val mixer = mixer()
        mixer.offered()
        MixerSink(output, mixer).open(cd).pause()
        highRates.value = true
        calls.clear()
        assertEquals(true, mixer.takesHighRates())
        assertEquals(listOf("clear", "clear", "set 192000/16", "clear"), calls)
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

    private val lines = mutableListOf<String>()

    private fun TestScope.linesOf(play: TestScope.() -> Unit): List<String> {
        lines.clear()
        Logger.setLogWriters(
            object : LogWriter() {
                override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
                    if (tag == "CasaAmp.Mixer") lines += message
                }
            },
        )
        try {
            play()
        } finally {
            Logger.setLogWriters(platformLogWriter())
        }
        return lines.toList()
    }

    private val hiResOpens = "a track opens: 192000 Hz 24 bit 2 ch"

    @Test
    fun everyTrackThatOpensSaysWhatItsMixerWasSetToOrWhyItWasNot() = runTest {
        fun opens(format: SinkFormat = hiRes, mixer: TrackMixer = mixer()) = linesOf { MixerSink(output, mixer).open(format) }
        val listing = "the DAC's mixer can be: 16 and 32 bit"
        assertEquals(listOf(listing, hiResOpens, "192000 Hz 32 bit taken"), opens())
        assertEquals(listOf(listing, "a track opens: 88200 Hz 24 bit 2 ch", "nothing set: no mixer at 88200 Hz, only at 44100 48000 192000"), opens(SinkFormat(88_200, 2, 24)))
        assertEquals("nothing set: only stereo is followed", opens(SinkFormat(44_100, 1, 16)).last())
        assertEquals(listOf(hiResOpens, "nothing set: it takes Android 14"), opens(mixer = mixer(system = null)))
        control.takes = false
        val refused = mixer()
        assertEquals("192000 Hz 32 bit refused", opens(mixer = refused).last())
        assertEquals("nothing set: the DAC's mixer took or kept no format before", opens(mixer = refused).last())
        control.dac = UsbDac(DAC, emptyList(), "float only")
        assertEquals("nothing set: none of what is listed can be used", opens().last())
        control.dac = null
        assertEquals(listOf(hiResOpens, "nothing set: media goes to BLUETOOTH"), opens())
    }

    @Test
    fun whatIsKnownOfTheDacItselfStandsBesideWhatItsMixerIsSaidToTake() = runTest {
        control.dac = UsbDac(DAC, listOf(MixerFormat(192_000, 24)), "192000", "24 bit: 96000")
        assertEquals(listOf("the DAC's mixer can be: 192000", "the DAC itself: 24 bit: 96000"), linesOf { MixerSink(output, mixer()).open(hiRes) }.take(2))
    }

    @Test
    fun whatTheSystemListsIsLoggedWheneverItChangesAlsoByTheTrial() = runTest {
        control.quiet = true
        control.afterSet = UsbDac(DAC, listOf(MixerFormat(48_000, 16)), "48000 alone")
        val mixer = mixer()
        val trial = linesOf { mixer.offered() }
        assertEquals(listOf("the DAC's mixer can be: 16 and 32 bit", "trying the DAC", "192000 Hz 16 bit taken", "the DAC's mixer can be: 48000 alone"), trial)
        assertEquals(listOf("a track opens: 44100 Hz 16 bit 2 ch", "nothing set: no mixer at 44100 Hz, only at 48000"), linesOf { MixerSink(output, mixer).open(cd) })
    }
}
