package com.skullpluggery.casaamp.core.audio

import com.skullpluggery.casaamp.core.audio.NotBitPerfectReason as Reason
import com.skullpluggery.casaamp.core.model.AudioFidelity
import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.AudioProcessing
import com.skullpluggery.casaamp.core.model.AudioQuality
import com.skullpluggery.casaamp.core.model.CrossfadeMode
import com.skullpluggery.casaamp.core.model.DspDetails
import com.skullpluggery.casaamp.core.model.DspFilter
import com.skullpluggery.casaamp.core.model.DspFilterType
import com.skullpluggery.casaamp.core.model.DspState
import com.skullpluggery.casaamp.core.model.MeasurementSource
import com.skullpluggery.casaamp.core.model.Normalization
import com.skullpluggery.casaamp.core.model.NormalizationMode
import com.skullpluggery.casaamp.core.model.OutputDetails
import com.skullpluggery.casaamp.core.model.OutputProtocol
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.QueueProcessing
import com.skullpluggery.casaamp.core.model.StreamDetails
import com.skullpluggery.casaamp.core.model.StreamQualityInfo
import com.skullpluggery.casaamp.core.providers.ProviderNames
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal val FLAC_16_44 = AudioFormat("flac", 44100, 16)
internal val FLAC_24_44 = AudioFormat("flac", 44100, 24)
internal val FLAC_24_48 = AudioFormat("flac", 48000, 24)
internal val FLAC_24_96 = AudioFormat("flac", 96000, 24)
/* DSD64 as ffprobe reports it, by its bytes. */
internal val DSD_64 = AudioFormat("dsf", 352_800, 8, codecType = "dsd_lsbf_planar")
internal val NAMES = ProviderNames(mapOf("qobuz--a1" to "Qobuz"), mapOf("qobuz" to "Qobuz"))

private val UNTOUCHED = QueueProcessing(pcmFormat = AudioFormat("s16le", 44100, 16), crossfadeMode = CrossfadeMode.DISABLED)
private val NO_DSP = DspDetails(DspState.DISABLED)

internal fun stream(
    source: AudioFormat? = FLAC_16_44,
    delivered: AudioFormat? = source,
    inputQuality: AudioQuality = AudioQuality.LOSSLESS,
    outputQuality: AudioQuality = inputQuality,
    bitPerfect: Boolean? = true,
    queue: QueueProcessing? = UNTOUCHED,
    dsp: DspDetails? = NO_DSP,
    playerIds: List<String> = listOf("living"),
    outputs: List<OutputDetails> = listOf(OutputDetails(playerIds, dsp, delivered, AudioFidelity(outputQuality, bitPerfect))),
    withChain: Boolean = true,
) = StreamDetails(
    provider = "qobuz--a1",
    audioFormat = source,
    audioProcessing = if (withChain) AudioProcessing(AudioFidelity(inputQuality, null), queue, outputs) else null,
)

private fun local(
    output: OutputFormat? = OutputFormat(44100, 16, fromDevice = true),
    volume: Int = 100,
    muted: Boolean = false,
    decoded: StreamQualityInfo? = StreamQualityInfo("FLAC", 44100, 16),
    timingAdjusted: Boolean = true,
) = LocalStage(decoded, output, volume, muted, timingAdjusted = timingAdjusted)

private fun path(stream: StreamDetails, local: LocalStage? = null, speaker: String = "living", leader: String = speaker) =
    audioPathOf(stream, speaker, leader, local, NAMES)!!

private fun assertVerdict(verdict: PathVerdict, path: AudioPath, vararg reasons: Reason) {
    assertEquals(reasons.toList(), path.reasons)
    assertEquals(verdict, path.verdict)
}

private fun AudioPath.outputStage() = stages.filterIsInstance<PathStage.Output>().single()

class AudioPathTest {
    @Test fun theLineAndThePathNameOneSourceAndFormat() {
        listOf(null, local()).forEach { stage ->
            val playing = stream(FLAC_16_44)
            val path = audioPathOf(playing, "living", "living", stage, NAMES)!!
            val source = path.stages.filterIsInstance<PathStage.Source>().single()
            assertEquals("Qobuz", path.line?.source?.name)
            assertEquals(path.line?.source, source.provider)
            assertEquals(path.line?.format, source.format)
            assertEquals(path.line, qualityLineOf(playing, "living", "living", stage, NAMES))
        }
    }

    @Test fun noStreamGivesNoPath() {
        assertNull(audioPathOf(null, "living", "living", null, NAMES))
    }

    @Test fun noChainGivesOnlyTheSource() {
        val path = path(stream(withChain = false), local())
        val source = assertIs<PathStage.Source>(path.stages.single())
        assertEquals("Qobuz", source.provider?.name)
        assertEquals(FormatParts("FLAC", lossless = true, bitDepth = 16, sampleRate = 44100), source.format)
    }

    @Test fun groupedSpeakerUsesItsLeadersOutput() {
        val outputs = listOf(
            OutputDetails(listOf("patio"), NO_DSP, AudioFormat("mp3", 44100, 16, bitRate = 320), AudioFidelity(AudioQuality.STANDARD, false)),
            OutputDetails(listOf("living", "kitchen"), NO_DSP, FLAC_16_44, AudioFidelity(AudioQuality.LOSSLESS, true)),
        )
        val path = path(stream(outputs = outputs), speaker = "kitchen", leader = "living")
        assertEquals(PathVerdict.BIT_PERFECT, path.verdict)
        val delivery = path.stages.filterIsInstance<PathStage.Delivery>().single()
        assertEquals("FLAC", delivery.format?.codec)
        assertEquals(AudioQuality.LOSSLESS, delivery.quality)
        assertEquals(true, delivery.bitPerfect)
    }

    @Test fun groupedSpeakerUsesItsOwnEntryWhenListedSeparately() {
        val outputs = listOf(
            OutputDetails(listOf("living"), NO_DSP, FLAC_16_44, AudioFidelity(AudioQuality.LOSSLESS, true)),
            OutputDetails(listOf("kitchen"), NO_DSP, AudioFormat("mp3", 44100, 16, bitRate = 320), AudioFidelity(AudioQuality.STANDARD, false)),
        )
        val kitchen = path(stream(outputs = outputs), speaker = "kitchen", leader = "living")
        val delivered = kitchen.stages.filterIsInstance<PathStage.Delivery>().single().format
        assertEquals(FormatParts("MP3", lossless = false, sampleRate = 44100, bitRate = 320), delivered)
        assertVerdict(PathVerdict.FAIR, kitchen, Reason.LossyDelivery(delivered, PathVerdict.FAIR))
        val notListed = path(stream(outputs = outputs.take(1)), speaker = "kitchen", leader = "living")
        assertEquals(PathVerdict.BIT_PERFECT, notListed.verdict)
    }

    @Test fun localStagesOnlyForThisDevice() {
        assertEquals(
            listOf(PathStage.Source::class, PathStage.Server::class, PathStage.Delivery::class),
            path(stream()).stages.map { it::class },
        )
        assertFalse(path(stream()).onThisDevice)
        assertTrue(path(stream(), local()).onThisDevice)
    }

    @Test fun stagesAreInOrder() {
        val path = path(stream(), local(volume = 70))
        assertEquals(
            listOf(
                PathStage.Source::class, PathStage.Server::class, PathStage.Delivery::class,
                PathStage.Decoder::class, PathStage.Volume::class, PathStage.Output::class,
            ),
            path.stages.map { it::class },
        )
        assertEquals(PathStage.Volume(70, false), path.stages[4])
        assertEquals(FormatParts("FLAC", lossless = true, bitDepth = 16, sampleRate = 44100), (path.stages[3] as PathStage.Decoder).decoded)
        assertNull((path(stream(), local(decoded = null)).stages[3] as PathStage.Decoder).decoded)
        val server = path.stages[1] as PathStage.Server
        assertEquals(FormatParts("PCM", lossless = true, bitDepth = 16, sampleRate = 44100), server.pcm)
    }

    @Test fun aPlayerIsReachedByItsActiveProtocolOnly() {
        val player = Player("living", outputProtocols = listOf(OutputProtocol("living", "SONOS", isNative = true), OutputProtocol("a", "AirPlay"), OutputProtocol("b", "")))
        val via = { active: String? -> player.copy(activeOutputProtocol = active).reachedVia }
        assertEquals("AirPlay", via("a"))
        assertEquals("SONOS", via("native"))
        listOf(null, "gone", "b").forEach { assertNull(via(it)) }
    }

    @Test fun matchedPcmMeansTheServerDidTheOneConversion() {
        val pcm = AudioFormat("s16le", 48000, 16)
        val path = path(stream(FLAC_16_44, delivered = pcm, bitPerfect = false), local(output = OutputFormat(48000, 16, fromDevice = true)))
        assertVerdict(PathVerdict.GOOD, path, Reason.Resampled(44100, 48000), Reason.TimingAdjusted)
        val output = path.outputStage()
        assertTrue(output.matchedByServer)
        assertFalse(output.resampled)
        assertFalse(output.depthReduced)
        assertEquals(OutputFormat(48000, 16, fromDevice = true), output.output)
    }

    @Test fun aMixerThatFollowsTheTrackChangesNothing() {
        val hiRes = AudioFormat("flac", 192_000, 24)
        val dac = OutputFormat(48_000, null, fromDevice = true, mixerFormats = listOf(MixerFormat(192_000, 32)))
        fun reasons(output: OutputFormat) = path(stream(hiRes, delivered = hiRes, inputQuality = AudioQuality.HI_RES), local(output = output)).reasons
        assertEquals(listOf<Reason>(Reason.TimingAdjusted), reasons(dac.runningAt(RunningMixer(192_000, 32))).filter { it.place == PathPlace.DEVICE })
        assertTrue(Reason.OutputResampled(192_000, 48_000) in reasons(dac))
    }

    @Test fun whatTheServerConvertsForADacIsItsOwnChangeAlone() {
        val dac = OutputFormat(48_000, null, fromDevice = true, mixerFormats = listOf(MixerFormat(48_000, 24))).runningAt(RunningMixer(48_000, 24))
        val sent = path(stream(FLAC_24_44, delivered = FLAC_24_48, inputQuality = AudioQuality.HI_RES, bitPerfect = false), local(output = dac))
        assertVerdict(PathVerdict.GOOD, sent, Reason.Resampled(44_100, 48_000), Reason.TimingAdjusted)
    }

    @Test fun withHighRatesOffAHiResTrackIsConvertedByTheServerAndByNothingElse() {
        val hiRes = AudioFormat("flac", 192_000, 24)
        val dac = OutputFormat(48_000, null, fromDevice = true, mixerFormats = listOf(48_000, 192_000).map { MixerFormat(it, 24) }).runningAt(RunningMixer(48_000, 24))
        val sent = path(stream(hiRes, delivered = FLAC_24_48, inputQuality = AudioQuality.HI_RES, bitPerfect = false), local(output = dac))
        assertVerdict(PathVerdict.GOOD, sent, Reason.Resampled(192_000, 48_000), Reason.TimingAdjusted)
    }

    @Test fun cd44kDeliveredIntoA48kOutputIsResampledOnThisDevice() {
        val path = path(stream(), local(output = OutputFormat(48000, 16, fromDevice = true)))
        assertTrue(path.outputStage().resampled)
        assertFalse(path.outputStage().matchedByServer)
        assertEquals(true, path.stages.filterIsInstance<PathStage.Delivery>().single().bitPerfect)
    }

    @Test fun twentyFourBitIntoASixteenBitOutputIsReducedOnThisDevice() {
        val path = path(
            stream(FLAC_24_48, inputQuality = AudioQuality.HI_RES),
            local(output = OutputFormat(48000, 16, fromDevice = true), decoded = StreamQualityInfo("FLAC", 48000, 24)),
        )
        assertTrue(path.outputStage().depthReduced)
        assertFalse(path.outputStage().resampled)
    }

    @Test fun aFloatOrWiderContainerIsNotDepthToLose() {
        val float = AudioFormat("f32le", 44100, 32)
        val path = path(stream(FLAC_16_44, delivered = float), local(output = OutputFormat(44100, 16, fromDevice = true)))
        assertVerdict(PathVerdict.EXCELLENT, path, Reason.TimingAdjusted)
        assertFalse(path.outputStage().depthReduced)
        val wider = path(stream(FLAC_16_44, delivered = AudioFormat("s24le", 44100, 24)), local(output = OutputFormat(44100, 16, fromDevice = true)))
        assertVerdict(PathVerdict.EXCELLENT, wider, Reason.TimingAdjusted)
    }

    @Test fun anUnknownOutputClaimsNothing() {
        val unknown = path(stream(), local(output = null))
        assertNull(unknown.outputStage().output)
        assertFalse(unknown.outputStage().resampled)
        assertFalse(unknown.outputStage().depthReduced)
        assertFalse(unknown.outputStage().matchedByServer)
        val depthNotReported = path(stream(FLAC_24_48, inputQuality = AudioQuality.HI_RES), local(output = OutputFormat(48000, null, fromDevice = false)))
        assertFalse(depthNotReported.outputStage().depthReduced)
    }

    @Test fun theStagesSayWhatEachChangeWasFrom() {
        val resampled = path(stream(FLAC_24_96, delivered = AudioFormat("flac", 48000, 16), inputQuality = AudioQuality.HI_RES))
        val delivery = resampled.stages.filterIsInstance<PathStage.Delivery>().single()
        assertEquals(96000, delivery.resampledFrom)
        assertEquals(24, delivery.depthReducedFrom)
        val untouched = path(stream()).stages.filterIsInstance<PathStage.Delivery>().single()
        assertNull(untouched.resampledFrom)
        assertNull(untouched.depthReducedFrom)
        val output = path(stream(FLAC_24_44, inputQuality = AudioQuality.HI_RES), local(output = OutputFormat(48000, 16, fromDevice = true))).outputStage()
        assertEquals(44100, output.reachingRate)
        assertEquals(24, output.carriedDepth)
    }

    @Test fun aLosslessPathToAnotherSpeakerWithNothingAgainstItIsBitPerfect() {
        assertVerdict(PathVerdict.BIT_PERFECT, path(stream()))
        assertEquals(5.0, path(stream()).stars)
        assertEquals(AudioQuality.LOSSLESS, path(stream()).sourceQuality)
    }

    @Test fun whatThisDeviceLeavesAloneIsBitPerfectAsOnAnyOtherSpeaker() {
        val path = path(stream(), local(timingAdjusted = false))
        assertVerdict(PathVerdict.BIT_PERFECT, path)
        assertEquals(5.0, path.stars)
        assertEquals(PathOutcome.BIT_PERFECT, path.outcome)
        assertNull(path.decidedBy)
        assertEquals(4.5, path(stream(bitPerfect = false), local(volume = 80, timingAdjusted = false)).let { it.stars!! + 1 }, "another change still costs")
    }

    @Test fun theVolumeOfTheDeviceItselfCountsAsTheAppsOwn() {
        fun path(system: SystemVolume, volume: Int = 100) = path(stream(), local(volume = volume, timingAdjusted = false).copy(system = system))
        assertVerdict(PathVerdict.BIT_PERFECT, path(SystemVolume(100, muted = false)))
        assertVerdict(PathVerdict.EXCELLENT, path(SystemVolume(60, muted = false)), Reason.InAppVolume(60))
        assertVerdict(PathVerdict.EXCELLENT, path(SystemVolume(50, muted = false), volume = 80), Reason.InAppVolume(40))
        assertVerdict(PathVerdict.EXCELLENT, path(SystemVolume(1, muted = false), volume = 1), Reason.InAppVolume(1))
        assertEquals(PathStage.Volume(40, muted = false), path(SystemVolume(50, muted = false), volume = 80).stages.filterIsInstance<PathStage.Volume>().single())
        assertVerdict(PathVerdict.EXCELLENT, path(SystemVolume(100, muted = true)), Reason.Muted)
    }

    @Test fun thisDevicesOwnPlayerAdjustsTheTimingSoItIsNeverBitPerfect() {
        val cdIntoUnreportedDepth = local(output = OutputFormat(44100, null, fromDevice = false))
        val clean = listOf(
            path(stream(), local()),
            path(stream(), cdIntoUnreportedDepth),
            path(stream(delivered = AudioFormat("f32le", 44100, 32)), cdIntoUnreportedDepth),
        )
        clean.forEach {
            assertVerdict(PathVerdict.EXCELLENT, it, Reason.TimingAdjusted)
            assertEquals(4.0, it.stars)
            assertEquals(QualityTier.LOSSLESS, it.line?.tier)
        }
    }

    @Test fun theTimingOnlyHoldsAPathAtFourStarsAndCostsNothingBesideAnotherChange() {
        val bluetooth = OutputFormat(44100, 16, true, OutputDevice("Headphones", OutputRoute.BLUETOOTH, null, null))
        val equaliser = DspDetails(DspState.ENABLED, filters = listOf(DspFilter(DspFilterType.PARAMETRIC_EQ)))
        val expected = listOf(
            path(stream(), local()) to listOf(1.0),
            path(stream(), local(volume = 80)) to listOf(1.0, 0.0),
            path(stream(), local(volume = 80, muted = true)) to listOf(1.0, 0.5, 0.0),
            path(stream(), local(OutputFormat(48000, 16, fromDevice = true))) to listOf(2.0, 0.0),
            path(stream(dsp = equaliser, bitPerfect = false), local()) to listOf(2.0, 0.0),
            path(stream(), local(bluetooth)) to listOf(3.0, 0.0),
        )
        expected.forEach { (path, costs) ->
            assertEquals(Reason.TimingAdjusted, path.reasons.last())
            assertEquals(costs, path.starCosts)
        }
        assertEquals(listOf(4.0, 4.0, 3.5, 3.0, 3.0, 2.0), expected.map { (path, _) -> path.stars })
        assertEquals(
            listOf(PathVerdict.EXCELLENT, PathVerdict.EXCELLENT, PathVerdict.EXCELLENT, PathVerdict.GOOD, PathVerdict.GOOD, PathVerdict.FAIR),
            expected.map { (path, _) -> path.verdict },
        )
    }

    @Test fun levelChangesAreExcellent() {
        val gain = Normalization(NormalizationMode.MEASUREMENT_ONLY, appliedGainDb = -5.8)
        val live = Normalization(NormalizationMode.DYNAMIC, appliedGainDb = null)
        assertVerdict(PathVerdict.EXCELLENT, path(stream(queue = UNTOUCHED.copy(normalization = gain), bitPerfect = false)), Reason.Normalisation)
        assertVerdict(PathVerdict.EXCELLENT, path(stream(queue = UNTOUCHED.copy(normalization = live), bitPerfect = false)), Reason.Normalisation)
        listOf(CrossfadeMode.STANDARD_CROSSFADE, CrossfadeMode.SMART_CROSSFADE).forEach {
            assertVerdict(PathVerdict.EXCELLENT, path(stream(queue = UNTOUCHED.copy(crossfadeMode = it), bitPerfect = false)), Reason.Crossfade)
        }
        assertVerdict(PathVerdict.EXCELLENT, path(stream(queue = UNTOUCHED.copy(crossfadeMode = CrossfadeMode.VOICE_OVER), bitPerfect = false)), Reason.VoiceOver)
        assertVerdict(PathVerdict.EXCELLENT, path(stream(), local(volume = 80)), Reason.InAppVolume(80), Reason.TimingAdjusted)
        assertVerdict(PathVerdict.EXCELLENT, path(stream(), local(muted = true)), Reason.Muted, Reason.TimingAdjusted)
    }

    @Test fun aLastStepThatCannotBeConfirmedIsExcellent() {
        assertVerdict(PathVerdict.EXCELLENT, path(stream(), local(output = null)), Reason.OutputNotDetected, Reason.TimingAdjusted)
        listOf(null, false).forEach { assertVerdict(PathVerdict.EXCELLENT, path(stream(bitPerfect = it)), Reason.ServerUnconfirmed) }
    }

    @Test fun aDepthTheOutputDoesNotReportCostsNothing() {
        val speaker = OutputFormat(48000, null, fromDevice = true, OutputDevice(null, OutputRoute.BUILT_IN, 48000, null))
        val deep = path(stream(FLAC_24_48, inputQuality = AudioQuality.HI_RES), local(output = speaker))
        assertVerdict(PathVerdict.EXCELLENT, deep, Reason.TimingAdjusted)
        assertEquals(24, deep.outputStage().carriedDepth)
        assertEquals(QualityTier.HI_RES, deep.line?.tier)
        assertEquals(24, deep.line?.format?.bitDepth)
        val resampled = path(stream(FLAC_24_96, delivered = FLAC_24_48, inputQuality = AudioQuality.HI_RES, bitPerfect = false), local(output = speaker))
        assertVerdict(PathVerdict.GOOD, resampled, Reason.Resampled(96000, 48000), Reason.TimingAdjusted)
    }

    @Test fun whatReshapesTheSamplesIsGood() {
        val hiRes = { delivered: AudioFormat -> path(stream(FLAC_24_96, delivered = delivered, inputQuality = AudioQuality.HI_RES, bitPerfect = false)) }
        assertVerdict(PathVerdict.GOOD, hiRes(FLAC_24_48), Reason.Resampled(96000, 48000))
        assertVerdict(PathVerdict.GOOD, hiRes(AudioFormat("flac", 96000, 16)), Reason.ReducedDepth(24, 16))
        val surround = AudioFormat("flac", 44100, 16, channels = 6)
        assertVerdict(PathVerdict.GOOD, path(stream(surround, delivered = FLAC_16_44, bitPerfect = false)), Reason.ChannelsChanged(6, 2))
        val equaliser = DspDetails(DspState.ENABLED, filters = listOf(DspFilter(DspFilterType.PARAMETRIC_EQ)))
        listOf(equaliser, DspDetails(DspState.ENABLED, outputGain = -1.5)).forEach {
            assertVerdict(PathVerdict.GOOD, path(stream(dsp = it, bitPerfect = false)), Reason.Dsp)
        }
        assertVerdict(PathVerdict.GOOD, path(stream(queue = UNTOUCHED.copy(playbackSpeed = 1.25), bitPerfect = false)), Reason.PlaybackSpeed(1.25))
        assertVerdict(PathVerdict.GOOD, path(stream(queue = UNTOUCHED.copy(overlayActive = true), bitPerfect = false)), Reason.Overlay)
    }

    @Test fun anOutputThatReshapesTheSamplesIsGood() {
        val output = OutputFormat(48000, 16, fromDevice = true)
        assertVerdict(PathVerdict.GOOD, path(stream(), local(output)), Reason.OutputResampled(44100, 48000), Reason.TimingAdjusted)
        val deep = stream(FLAC_24_48, inputQuality = AudioQuality.HI_RES)
        assertVerdict(PathVerdict.GOOD, path(deep, local(output)), Reason.OutputReducedDepth(24, 16), Reason.TimingAdjusted)
        val asFloat = stream(FLAC_24_44, delivered = AudioFormat("f32le", 44100, 32), inputQuality = AudioQuality.HI_RES)
        assertVerdict(PathVerdict.GOOD, path(asFloat, local()), Reason.OutputReducedDepth(24, 16), Reason.TimingAdjusted)
    }

    @Test fun dsdHasNoBitDepthToKeepOrLose() {
        val hiRes = { delivered: AudioFormat, stage: LocalStage? -> path(stream(DSD_64, delivered, AudioQuality.HI_RES, bitPerfect = false), stage) }
        val toPcm = hiRes(FLAC_24_48, local(output = OutputFormat(48000, 16, fromDevice = true)))
        assertEquals(FormatParts("DSD", lossless = true, sampleRate = 352_800), toPcm.stages.filterIsInstance<PathStage.Source>().single().format)
        assertVerdict(PathVerdict.GOOD, toPcm, Reason.Resampled(352_800, 48_000), Reason.OutputReducedDepth(24, 16), Reason.TimingAdjusted)
        val native = path(stream(DSD_64, inputQuality = AudioQuality.HI_RES), local(output = OutputFormat(352_800, 16, fromDevice = true)))
        assertVerdict(PathVerdict.EXCELLENT, native, Reason.TimingAdjusted)
        assertNull(native.outputStage().carriedDepth)
        assertNull(path(stream(FLAC_24_96, DSD_64, AudioQuality.HI_RES)).stages.filterIsInstance<PathStage.Delivery>().single().depthReducedFrom)
    }

    @Test fun bluetoothIsALossyLastStepOnlyWhereThisDeviceUsesIt() {
        fun via(route: OutputRoute?, volume: Int = 100) = local(OutputFormat(44100, 16, true, OutputDevice("Headphones", route, null, null)), volume)
        val bluetooth = via(OutputRoute.BLUETOOTH)
        assertVerdict(PathVerdict.FAIR, path(stream(), bluetooth), Reason.Bluetooth, Reason.TimingAdjusted)
        assertVerdict(PathVerdict.FAIR, path(stream(), via(OutputRoute.BLUETOOTH, volume = 80)), Reason.Bluetooth, Reason.InAppVolume(80), Reason.TimingAdjusted)
        (OutputRoute.entries - OutputRoute.BLUETOOTH + null).forEach { assertVerdict(PathVerdict.EXCELLENT, path(stream(), via(it)), Reason.TimingAdjusted) }
        val mp3 = AudioFormat("mp3", 44100, 16, bitRate = 320)
        assertVerdict(
            PathVerdict.FAIR,
            path(stream(mp3, FLAC_16_44, AudioQuality.STANDARD, bitPerfect = false), bluetooth),
            Reason.LossySource(320, PathVerdict.FAIR),
            Reason.Bluetooth,
            Reason.TimingAdjusted,
        )
    }

    /* Of the source, of what is sent, and of what comes out. */
    private fun tiers(path: AudioPath) = Triple(
        tierOf(path.stages.filterIsInstance<PathStage.Source>().single().quality),
        tierOf(path.stages.filterIsInstance<PathStage.Delivery>().single().quality),
        path.line?.tier,
    )

    @Test fun theSourceKeepsItsTierAndTheOutputHasTheOneThatComesOut() {
        val hiResTo = { delivered: AudioFormat, rated: AudioQuality -> tiers(path(stream(FLAC_24_96, delivered, AudioQuality.HI_RES, rated, bitPerfect = false))) }
        assertEquals(Triple(QualityTier.HI_RES, QualityTier.HI_RES, QualityTier.HI_RES), hiResTo(FLAC_24_48, AudioQuality.HI_RES))
        assertEquals(Triple(QualityTier.HI_RES, QualityTier.LOSSLESS, QualityTier.LOSSLESS), hiResTo(FLAC_16_44, AudioQuality.LOSSLESS))
        val opus = AudioFormat("opus", 48000, 16, bitRate = 256)
        val lossyRatings = listOf(AudioQuality.STANDARD, AudioQuality.UNKNOWN, AudioQuality.LOSSLESS)
        lossyRatings.forEach { assertEquals(Triple(QualityTier.HI_RES, null, null), hiResTo(opus, it)) }
        val mp3 = AudioFormat("mp3", 44100, 16, bitRate = 320)
        lossyRatings.forEach { assertEquals(Triple(null, null, null), tiers(path(stream(mp3, FLAC_16_44, AudioQuality.STANDARD, it, bitPerfect = false)))) }
    }

    @Test fun whatIsSentUnratedHasTheTierOfItsFormatAsTheOutputHas() {
        val unrated = stream(FLAC_24_96, FLAC_16_44, AudioQuality.HI_RES, AudioQuality.UNKNOWN, bitPerfect = false)
        assertEquals(Triple(QualityTier.HI_RES, QualityTier.LOSSLESS, QualityTier.LOSSLESS), tiers(path(unrated)))
    }

    @Test fun afterTheSourceNothingIsCalledLosslessOnceTheOutputIsLossy() {
        val hiRes = stream(FLAC_24_48, inputQuality = AudioQuality.HI_RES)
        val output = OutputFormat(48000, 24, true, OutputDevice("Headphones", OutputRoute.USB, null, null))
        val overBluetooth = output.copy(device = output.device?.copy(route = OutputRoute.BLUETOOTH))
        assertEquals(Triple(QualityTier.HI_RES, QualityTier.HI_RES, QualityTier.HI_RES), tiers(path(hiRes, local(output))))
        assertEquals(Triple(QualityTier.HI_RES, QualityTier.HI_RES, QualityTier.HI_RES), tiers(path(hiRes)))
        assertEquals(Triple(QualityTier.HI_RES, null, null), tiers(path(hiRes, local(overBluetooth))))
        val toMp3 = stream(FLAC_24_48, AudioFormat("mp3", 44100, 16, bitRate = 320), AudioQuality.HI_RES, AudioQuality.STANDARD, bitPerfect = false)
        assertEquals(Triple(QualityTier.HI_RES, null, null), tiers(path(toMp3)))
        assertEquals(Triple(null, null, null), tiers(path(stream(AudioFormat("mulaw", 8000, 16), FLAC_16_44))))
    }

    @Test fun aStreamThisDeviceDecodesAsOpusIsLossyWhateverTheServerStillSays() {
        val output = OutputFormat(48000, 24, fromDevice = true)
        val opus = local(output, decoded = StreamQualityInfo("OPUS", 48000, 16))
        val hiRes = { delivered: AudioFormat, rated: AudioQuality -> stream(FLAC_24_48, delivered, AudioQuality.HI_RES, rated) }
        val current = path(hiRes(AudioFormat("opus", 48000, 16), AudioQuality.UNKNOWN), opus)
        val outdated = path(hiRes(FLAC_24_48, AudioQuality.HI_RES), opus)
        listOf(current, outdated).forEach {
            val reason = Reason.LossyDelivery(FormatParts("OPUS", lossless = false, sampleRate = 48000), PathVerdict.FAIR)
            assertVerdict(PathVerdict.FAIR, it, reason, Reason.TimingAdjusted)
            assertEquals(listOf(3.0, 0.0), it.starCosts)
            val delivery = it.stages.filterIsInstance<PathStage.Delivery>().single()
            assertEquals("OPUS", delivery.format?.codec)
            assertNull(tierOf(delivery.quality))
            assertEquals(QualityTier.HI_RES, tierOf(it.sourceQuality))
            assertNull(it.line?.tier)
            assertEquals("OPUS", it.line?.format?.codec)
        }
    }

    @Test fun aStreamThisDeviceDecodesAsFlacIsNotCalledLossyByAnOutdatedDescription() {
        val outdated = stream(FLAC_16_44, AudioFormat("opus", 48000, 16), outputQuality = AudioQuality.UNKNOWN, bitPerfect = false)
        val flac = path(outdated, local())
        assertVerdict(PathVerdict.EXCELLENT, flac, Reason.ServerUnconfirmed, Reason.TimingAdjusted)
        assertEquals(QualityTier.LOSSLESS, flac.line?.tier)
        assertEquals("FLAC", flac.line?.format?.codec)
        assertEquals("OPUS", path(outdated).line?.format?.codec)
    }

    @Test fun lossyAudioIsFairAndALowBitRateSourceIsPoor() {
        val mp3 = { rate: Int, quality: AudioQuality -> path(stream(AudioFormat("mp3", 44100, 16, bitRate = rate), FLAC_16_44, quality, bitPerfect = false)) }
        assertVerdict(PathVerdict.FAIR, mp3(320, AudioQuality.STANDARD), Reason.LossySource(320, PathVerdict.FAIR))
        assertVerdict(PathVerdict.FAIR, mp3(256, AudioQuality.UNKNOWN), Reason.LossySource(256, PathVerdict.FAIR))
        assertVerdict(PathVerdict.POOR, mp3(255, AudioQuality.UNKNOWN), Reason.LossySource(255, PathVerdict.POOR))
        assertVerdict(PathVerdict.POOR, mp3(0, AudioQuality.LOW), Reason.LossySource(null, PathVerdict.POOR))
        assertVerdict(
            PathVerdict.FAIR,
            path(stream(delivered = AudioFormat("aac", 44100, 16, bitRate = 256), outputQuality = AudioQuality.STANDARD, bitPerfect = false)),
            Reason.LossyDelivery(FormatParts("AAC", lossless = false, sampleRate = 44100, bitRate = 256), PathVerdict.FAIR),
        )
    }

    private fun onlyOutput(channel: String?, delivered: AudioFormat = FLAC_16_44) =
        listOf(OutputDetails(listOf("living"), NO_DSP, delivered, AudioFidelity(AudioQuality.LOSSLESS, false), channel))

    @Test fun aSpeakerThatPlaysOneChannelOrAMixOfBothIsGoodAndSaysWhich() {
        listOf("FL", "FR", "ALL", "LFE").forEach { channel ->
            val path = path(stream(outputs = onlyOutput(channel)))
            assertVerdict(PathVerdict.GOOD, path, Reason.ChannelRouting(channel))
            assertEquals(channel, path.stages.filterIsInstance<PathStage.Server>().single().sourceChannel)
        }
        assertVerdict(PathVerdict.GOOD, path(stream(outputs = onlyOutput("ALL", FLAC_16_44.copy(channels = 1)))), Reason.ChannelRouting("ALL"))
        val levelled = UNTOUCHED.copy(normalization = Normalization(NormalizationMode.FIXED_GAIN, appliedGainDb = 3.0))
        assertVerdict(PathVerdict.GOOD, path(stream(outputs = onlyOutput("FL"), queue = levelled)), Reason.ChannelRouting("FL"), Reason.Normalisation)
        assertVerdict(PathVerdict.EXCELLENT, path(stream(outputs = onlyOutput(null))), Reason.ServerUnconfirmed)
    }

    @Test fun aLossyDeliveryIsListedAndRatedByItsOwnQuality() {
        fun mp3(rate: Int) = AudioFormat("mp3", 44100, 16, bitRate = rate)
        fun delivered(rate: Int) = FormatParts("MP3", lossless = false, sampleRate = 44100, bitRate = rate)
        fun to(source: AudioFormat, input: AudioQuality, delivered: AudioFormat, output: AudioQuality) =
            path(stream(source, delivered, input, output, bitPerfect = false))
        val wma = AudioFormat("wma", 44100, 16, codecType = "wmalossless")
        assertVerdict(PathVerdict.FAIR, to(wma, AudioQuality.LOSSLESS, mp3(320), AudioQuality.STANDARD), Reason.LossyDelivery(delivered(320), PathVerdict.FAIR))
        assertVerdict(PathVerdict.POOR, to(FLAC_16_44, AudioQuality.LOSSLESS, mp3(128), AudioQuality.LOW), Reason.LossyDelivery(delivered(128), PathVerdict.POOR))
        assertVerdict(PathVerdict.POOR, to(FLAC_16_44, AudioQuality.LOSSLESS, mp3(128), AudioQuality.UNKNOWN), Reason.LossyDelivery(delivered(128), PathVerdict.POOR))

        val aac = AudioFormat("aac", 44100, 16, bitRate = 256)
        val source = Reason.LossySource(256, PathVerdict.FAIR)
        assertVerdict(PathVerdict.FAIR, to(aac, AudioQuality.STANDARD, mp3(320), AudioQuality.STANDARD), source, Reason.LossyDelivery(delivered(320), PathVerdict.FAIR))
        assertVerdict(PathVerdict.FAIR, to(aac, AudioQuality.STANDARD, aac, AudioQuality.STANDARD), source)
        assertVerdict(
            PathVerdict.POOR,
            to(mp3(320), AudioQuality.STANDARD, mp3(128), AudioQuality.LOW),
            Reason.LossyDelivery(delivered(128), PathVerdict.POOR),
            Reason.LossySource(320, PathVerdict.FAIR),
        )
    }

    @Test fun aTelephoneCodecIsLossyWhateverTheServerSays() {
        listOf("alaw", "mulaw").forEach { codec ->
            val path = path(stream(AudioFormat(codec, 44100, 16), FLAC_16_44, AudioQuality.LOSSLESS, bitPerfect = false))
            assertVerdict(PathVerdict.POOR, path, Reason.LossySource(null, PathVerdict.POOR))
            assertEquals(AudioQuality.LOW, path.sourceQuality)
        }
    }

    @Test fun aBitRateInBitsPerSecondReadsAsKilobits() {
        val path = path(stream(AudioFormat("mp3", 44100, 16, bitRate = 96_000), FLAC_16_44, AudioQuality.UNKNOWN, bitPerfect = false))
        assertVerdict(PathVerdict.POOR, path, Reason.LossySource(96, PathVerdict.POOR))
        assertEquals(9_999, partsOf(AudioFormat("mp3", 44100, 16, bitRate = 9_999))?.bitRate)
    }

    @Test fun whatLeavesTheSamplesAloneIsNoReason() {
        val untouched = listOf(
            stream(queue = UNTOUCHED.copy(normalization = Normalization(NormalizationMode.SOURCE))),
            stream(queue = UNTOUCHED.copy(crossfadeMode = CrossfadeMode.SOURCE)),
            stream(queue = UNTOUCHED.copy(playbackSpeed = null)),
            stream(dsp = DspDetails(DspState.DISABLED, filters = listOf(DspFilter(DspFilterType.PARAMETRIC_EQ)))),
            stream(dsp = DspDetails(DspState.ENABLED)),
            stream(dsp = DspDetails(DspState.DISABLED_BY_UNSUPPORTED_GROUP, outputGain = -2.0)),
            stream(dsp = null),
        )
        untouched.forEach { assertEquals(PathVerdict.BIT_PERFECT, path(it).verdict) }
        assertNull(path(untouched[2]).stages.filterIsInstance<PathStage.Server>().single().playbackSpeed)
    }

    private fun rated(vararg reasons: Reason) = AudioPath(judged = true, AudioQuality.LOSSLESS, stages = emptyList(), reasons.toList(), onThisDevice = false)

    private fun assertRating(stars: Double, verdict: PathVerdict, costs: List<Double>, vararg reasons: Reason) {
        val path = rated(*reasons)
        assertEquals(costs, path.starCosts)
        assertEquals(stars, path.stars)
        assertEquals(verdict, path.verdict)
        assertEquals(MAX_STARS - stars, path.starCosts.sum())
    }

    @Test fun oneChangeCostsWhatItsCapLeavesOut() {
        assertRating(5.0, PathVerdict.BIT_PERFECT, emptyList())
        assertRating(4.0, PathVerdict.EXCELLENT, listOf(1.0), Reason.Normalisation)
        assertRating(3.0, PathVerdict.GOOD, listOf(2.0), Reason.Dsp)
        assertRating(2.0, PathVerdict.FAIR, listOf(3.0), Reason.LossySource(320, PathVerdict.FAIR))
        assertRating(1.0, PathVerdict.POOR, listOf(4.0), Reason.LossySource(96, PathVerdict.POOR))
    }

    @Test fun everyFurtherChangeCostsHalfAStarUpToOneStarTogether() {
        val resampled = Reason.Resampled(96000, 48000)
        assertRating(3.5, PathVerdict.EXCELLENT, listOf(1.0, 0.5), Reason.Normalisation, Reason.Crossfade)
        assertRating(2.5, PathVerdict.GOOD, listOf(2.0, 0.5), Reason.Dsp, Reason.Normalisation)
        assertRating(2.5, PathVerdict.GOOD, listOf(2.0, 0.5), resampled, Reason.Dsp)
        assertRating(2.0, PathVerdict.FAIR, listOf(2.0, 0.5, 0.5), resampled, Reason.Dsp, Reason.Normalisation)
        assertRating(
            2.0, PathVerdict.FAIR, listOf(2.0, 0.5, 0.5, 0.0, 0.0),
            resampled, Reason.Dsp, Reason.Normalisation, Reason.Crossfade, Reason.InAppVolume(80),
        )
    }

    @Test fun aPathKeepsHalfAStar() {
        assertRating(
            0.5, PathVerdict.POOR, listOf(4.0, 0.5, 0.0, 0.0),
            Reason.LossySource(96, PathVerdict.POOR), Reason.Dsp, Reason.Normalisation, Reason.Crossfade,
        )
    }

    @Test fun theReasonsComeMostSignificantFirstThenInTheOrderOfThePath() {
        val busy = UNTOUCHED.copy(
            normalization = Normalization(NormalizationMode.FIXED_GAIN, appliedGainDb = 3.0),
            crossfadeMode = CrossfadeMode.STANDARD_CROSSFADE,
            playbackSpeed = 1.5,
        )
        val path = path(
            stream(
                AudioFormat("mp3", 48000, 16, bitRate = 96),
                delivered = FLAC_16_44,
                inputQuality = AudioQuality.LOW,
                bitPerfect = false,
                queue = busy,
                dsp = DspDetails(DspState.ENABLED, inputGain = 2.0),
            ),
            local(output = OutputFormat(48000, 16, fromDevice = false), volume = 40),
        )
        assertVerdict(
            PathVerdict.POOR,
            path,
            Reason.LossySource(96, PathVerdict.POOR),
            Reason.Resampled(48000, 44100),
            Reason.Dsp,
            Reason.PlaybackSpeed(1.5),
            Reason.OutputResampled(44100, 48000),
            Reason.Normalisation,
            Reason.Crossfade,
            Reason.InAppVolume(40),
            Reason.TimingAdjusted,
        )
    }

    @Test fun aPathThatCannotBeJudgedHasNoVerdictAndNoReasons() {
        val dtsHd = AudioFormat("dtshd", 48000, 24)
        val unjudged = listOf(
            stream(withChain = false),
            stream(playerIds = listOf("patio")),
            stream(delivered = null),
            stream(delivered = AudioFormat("?", 44100, 16)),
            stream(source = null),
            stream(AudioFormat("mp3", 44100, 16, bitRate = 0), delivered = FLAC_16_44, inputQuality = AudioQuality.UNKNOWN),
            stream(queue = null),
            stream(dtsHd, delivered = FLAC_24_48, inputQuality = AudioQuality.UNKNOWN),
            stream(FLAC_24_48, delivered = dtsHd),
        )
        unjudged.map { path(it, local(volume = 50)) }.forEach {
            assertNull(it.verdict)
            assertNull(it.stars)
            assertEquals(emptyList(), it.reasons)
        }
    }

    @Test fun theSourceHasWhatTheServerMeasuredOfIt() {
        fun source(stream: StreamDetails) = path(stream).stages.filterIsInstance<PathStage.Source>().single()
        val told = source(stream().copy(loudness = -10.8, albumLoudness = -9.5, size = 3_000_000.0, duration = 193.7))
        assertEquals(listOf(-10.8, -9.5, 3_000_000.0, 193.7), listOf(told.loudness, told.albumLoudness, told.size, told.duration))
        val measured = { by: MeasurementSource -> source(stream(queue = UNTOUCHED.copy(normalization = Normalization(NormalizationMode.MEASUREMENT_ONLY, by, measuredLufs = -12.0)))) }
        assertEquals(-12.0 to null, measured(MeasurementSource.TRACK).run { loudness to albumLoudness })
        assertEquals(null to -12.0, measured(MeasurementSource.ALBUM).run { loudness to albumLoudness })
        assertEquals(null to null, measured(MeasurementSource.FALLBACK).run { loudness to albumLoudness })
        assertNull(source(stream().copy(size = 0.0)).size)
    }
}
