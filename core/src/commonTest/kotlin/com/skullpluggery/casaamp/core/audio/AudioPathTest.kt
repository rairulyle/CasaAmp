package com.skullpluggery.casaamp.core.audio

import com.skullpluggery.casaamp.core.audio.DeductionReason.CROSSFADE
import com.skullpluggery.casaamp.core.audio.DeductionReason.DSP
import com.skullpluggery.casaamp.core.audio.DeductionReason.IN_APP_VOLUME
import com.skullpluggery.casaamp.core.audio.DeductionReason.LOSSY_DELIVERY
import com.skullpluggery.casaamp.core.audio.DeductionReason.LOSSY_SOURCE
import com.skullpluggery.casaamp.core.audio.DeductionReason.LOSSY_SOURCE_LOW
import com.skullpluggery.casaamp.core.audio.DeductionReason.NORMALISATION
import com.skullpluggery.casaamp.core.audio.DeductionReason.OUTPUT_REDUCED_DEPTH
import com.skullpluggery.casaamp.core.audio.DeductionReason.OUTPUT_RESAMPLED
import com.skullpluggery.casaamp.core.audio.DeductionReason.PLAYBACK_SPEED
import com.skullpluggery.casaamp.core.audio.DeductionReason.REDUCED_DEPTH
import com.skullpluggery.casaamp.core.audio.DeductionReason.RESAMPLED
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
import com.skullpluggery.casaamp.core.model.Normalization
import com.skullpluggery.casaamp.core.model.NormalizationMode
import com.skullpluggery.casaamp.core.model.OutputDetails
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
) = LocalStage(decoded, output, volume, muted)

private fun path(stream: StreamDetails, local: LocalStage? = null, speaker: String = "living", leader: String = speaker) =
    audioPathOf(stream, speaker, leader, local, NAMES)!!

private fun AudioPath.reasons() = deductions.map { it.reason }

private fun assertVerdict(verdict: PathVerdict, path: AudioPath, vararg reasons: Reason) {
    assertEquals(reasons.toList(), path.reasons)
    assertEquals(verdict, path.verdict)
}

private fun AudioPath.outputStage() = stages.filterIsInstance<PathStage.Output>().single()

class AudioPathTest {
    @Test fun noStreamGivesNoPath() {
        assertNull(audioPathOf(null, "living", "living", null, NAMES))
    }

    @Test fun untouchedLosslessScores100AndIsBitPerfect() {
        val path = path(stream())
        assertEquals(100, path.score)
        assertEquals(AudioQuality.LOSSLESS, path.rating)
        assertTrue(path.bitPerfect)
        assertEquals(emptyList(), path.deductions)
    }

    @Test fun inAppVolumeBelowFullCostsFiveAndClearsBitPerfect() {
        val lowered = path(stream(), local(volume = 80))
        assertEquals(95, lowered.score)
        assertEquals(listOf(IN_APP_VOLUME), lowered.reasons())
        assertFalse(lowered.bitPerfect)
        assertFalse(path(stream(), local(muted = true)).bitPerfect)
        assertTrue(path(stream(), local()).bitPerfect)
        assertTrue(path(stream(), local()).outputStage().deliveredBitPerfect)
        assertFalse(path(stream(bitPerfect = null), local()).outputStage().deliveredBitPerfect)
    }

    @Test fun resampleCostsFifteen() {
        val path = path(stream(FLAC_24_96, delivered = FLAC_24_48, inputQuality = AudioQuality.HI_RES, bitPerfect = false))
        assertEquals(85, path.score)
        assertEquals(listOf(RESAMPLED), path.reasons())
        assertEquals(15, path.deductions.single().points)
    }

    @Test fun reducedBitDepthCostsTen() {
        val path = path(stream(FLAC_24_44, delivered = FLAC_16_44, inputQuality = AudioQuality.HI_RES, outputQuality = AudioQuality.LOSSLESS))
        assertEquals(90, path.score)
        assertEquals(listOf(REDUCED_DEPTH), path.reasons())
    }

    @Test fun lossySourceTiers() {
        val mp3 = { rate: Int -> AudioFormat("mp3", 44100, 16, bitRate = rate) }
        val low = path(stream(mp3(128), delivered = FLAC_16_44, inputQuality = AudioQuality.LOW))
        assertEquals(50, low.score)
        assertEquals(listOf(LOSSY_SOURCE_LOW), low.reasons())
        val high = path(stream(mp3(320), delivered = FLAC_16_44, inputQuality = AudioQuality.STANDARD))
        assertEquals(65, high.score)
        assertEquals(listOf(LOSSY_SOURCE), high.reasons())
        val atThreshold = path(stream(mp3(256), delivered = FLAC_16_44, inputQuality = AudioQuality.UNKNOWN))
        assertEquals(listOf(LOSSY_SOURCE), atThreshold.reasons())
        val below = path(stream(mp3(255), delivered = FLAC_16_44, inputQuality = AudioQuality.UNKNOWN))
        assertEquals(listOf(LOSSY_SOURCE_LOW), below.reasons())
    }

    @Test fun lossyDeliveryOfALosslessSourceCostsThirtyFive() {
        val aac = AudioFormat("aac", 44100, 16, bitRate = 256)
        val path = path(stream(FLAC_16_44, delivered = aac, outputQuality = AudioQuality.STANDARD))
        assertEquals(65, path.score)
        assertEquals(listOf(LOSSY_DELIVERY), path.reasons())
    }

    @Test fun normalisationWithZeroGainCostsNothing() {
        val zero = Normalization(NormalizationMode.MEASUREMENT_ONLY, appliedGainDb = 0.0)
        assertEquals(100, path(stream(queue = UNTOUCHED.copy(normalization = zero))).score)
        val levelledAtSource = Normalization(NormalizationMode.SOURCE)
        assertEquals(100, path(stream(queue = UNTOUCHED.copy(normalization = levelledAtSource))).score)
    }

    @Test fun normalisationWithGainCostsFive() {
        val gain = Normalization(NormalizationMode.MEASUREMENT_ONLY, appliedGainDb = -5.8)
        val path = path(stream(queue = UNTOUCHED.copy(normalization = gain), bitPerfect = false))
        assertEquals(95, path.score)
        assertEquals(listOf(NORMALISATION), path.reasons())
    }

    @Test fun liveNormalisationCostsFiveThoughItHasNoStaticGain() {
        val dynamic = Normalization(NormalizationMode.DYNAMIC, appliedGainDb = null)
        assertEquals(listOf(NORMALISATION), path(stream(queue = UNTOUCHED.copy(normalization = dynamic))).reasons())
    }

    @Test fun dspWithEffectiveFiltersCostsTen() {
        val eq = DspDetails(DspState.ENABLED, filters = listOf(DspFilter(DspFilterType.PARAMETRIC_EQ)))
        val path = path(stream(dsp = eq, bitPerfect = false))
        assertEquals(90, path.score)
        assertEquals(listOf(DSP), path.reasons())
        assertEquals(listOf(DSP), path(stream(dsp = DspDetails(DspState.ENABLED, outputGain = -1.5))).reasons())
    }

    @Test fun disabledDspCostsNothing() {
        val stored = DspDetails(DspState.DISABLED, filters = listOf(DspFilter(DspFilterType.PARAMETRIC_EQ)))
        assertEquals(100, path(stream(dsp = stored)).score)
        assertEquals(100, path(stream(dsp = DspDetails(DspState.ENABLED))).score)
        assertEquals(100, path(stream(dsp = DspDetails(DspState.DISABLED_BY_UNSUPPORTED_GROUP, outputGain = -2.0))).score)
        assertEquals(100, path(stream(dsp = null)).score)
    }

    @Test fun aSpeedNobodySentCostsNothingAndIsNotStated() {
        val path = path(stream(queue = UNTOUCHED.copy(playbackSpeed = null)))
        assertEquals(emptyList(), path.reasons())
        assertNull(path.stages.filterIsInstance<PathStage.Server>().single().playbackSpeed)
    }

    @Test fun playbackSpeedOtherThanOneCostsTen() {
        assertEquals(listOf(PLAYBACK_SPEED), path(stream(queue = UNTOUCHED.copy(playbackSpeed = 1.25))).reasons())
    }

    @Test fun crossfadeCostsThree() {
        assertEquals(97, path(stream(queue = UNTOUCHED.copy(crossfadeMode = CrossfadeMode.STANDARD_CROSSFADE))).score)
        assertEquals(listOf(CROSSFADE), path(stream(queue = UNTOUCHED.copy(crossfadeMode = CrossfadeMode.SMART_CROSSFADE))).reasons())
        assertEquals(100, path(stream(queue = UNTOUCHED.copy(crossfadeMode = CrossfadeMode.SOURCE))).score)
    }

    @Test fun deductionsAddUpAndNeverGoBelowZero() {
        val busy = UNTOUCHED.copy(
            normalization = Normalization(NormalizationMode.FIXED_GAIN, appliedGainDb = 3.0),
            crossfadeMode = CrossfadeMode.STANDARD_CROSSFADE,
        )
        val combined = path(stream(FLAC_24_96, delivered = AudioFormat("flac", 48000, 16), queue = busy))
        assertEquals(listOf(RESAMPLED, REDUCED_DEPTH, NORMALISATION, CROSSFADE), combined.reasons())
        assertEquals(100 - 15 - 10 - 5 - 3, combined.score)

        val everything = path(
            stream(
                AudioFormat("mp3", 48000, 16, bitRate = 96),
                delivered = AudioFormat("flac", 44100, 16),
                inputQuality = AudioQuality.LOW,
                queue = busy.copy(playbackSpeed = 1.5),
                dsp = DspDetails(DspState.ENABLED, inputGain = 2.0),
            ),
            local(output = OutputFormat(48000, 16, fromDevice = false), volume = 40),
        )
        assertEquals(
            listOf(LOSSY_SOURCE_LOW, RESAMPLED, DSP, PLAYBACK_SPEED, NORMALISATION, CROSSFADE, IN_APP_VOLUME, OUTPUT_RESAMPLED),
            everything.reasons(),
        )
        assertEquals(0, everything.score)
    }

    @Test fun noChainGivesNoScoreAndOnlyTheSource() {
        val path = path(stream(withChain = false), local())
        assertNull(path.score)
        assertEquals(AudioQuality.UNKNOWN, path.rating)
        assertFalse(path.bitPerfect)
        assertEquals(emptyList(), path.deductions)
        val source = assertIs<PathStage.Source>(path.stages.single())
        assertEquals("Qobuz", source.providerName)
        assertEquals("qobuz--a1", source.providerId)
        assertEquals(FormatParts("FLAC", lossless = true, bitDepth = 16, sampleRate = 44100), source.format)
    }

    @Test fun noMatchingOutputIsTreatedAsNoChain() {
        val path = path(stream(playerIds = listOf("patio")), local())
        assertNull(path.score)
        assertEquals(1, path.stages.size)
        assertFalse(path.bitPerfect)
    }

    @Test fun missingFormatsGiveNoScore() {
        assertNull(path(stream(delivered = null)).score)
        assertNull(path(stream(delivered = AudioFormat("?", 44100, 16))).score)
        assertNull(path(stream(source = null)).score)
        assertNull(path(stream(AudioFormat("mp3", 44100, 16, bitRate = 0), delivered = FLAC_16_44, inputQuality = AudioQuality.UNKNOWN)).score)
        assertNull(path(stream(queue = null)).score)
        val dtsHd = AudioFormat("dtshd", 48000, 24)
        assertNull(path(stream(dtsHd, delivered = FLAC_24_48, inputQuality = AudioQuality.UNKNOWN)).score)
        assertNull(path(stream(FLAC_24_48, delivered = dtsHd)).score)
        assertNull(path(stream(dtsHd, delivered = FLAC_24_48, inputQuality = AudioQuality.UNKNOWN)).stages.first().let { (it as PathStage.Source).format })
    }

    @Test fun groupedSpeakerUsesItsLeadersOutput() {
        val outputs = listOf(
            OutputDetails(listOf("patio"), NO_DSP, AudioFormat("mp3", 44100, 16, bitRate = 320), AudioFidelity(AudioQuality.STANDARD, false)),
            OutputDetails(listOf("living", "kitchen"), NO_DSP, FLAC_16_44, AudioFidelity(AudioQuality.LOSSLESS, true)),
        )
        val path = path(stream(outputs = outputs), speaker = "kitchen", leader = "living")
        assertEquals(100, path.score)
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
        assertEquals(AudioQuality.STANDARD, kitchen.rating)
        assertFalse(kitchen.bitPerfect)
        assertEquals(listOf(LOSSY_DELIVERY), kitchen.reasons())
        val notListed = path(stream(outputs = outputs.take(1)), speaker = "kitchen", leader = "living")
        assertEquals(AudioQuality.LOSSLESS, notListed.rating)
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

    @Test fun bitPerfectNullIsNotClaimed() {
        assertFalse(path(stream(bitPerfect = null)).bitPerfect)
        assertFalse(path(stream(bitPerfect = false)).bitPerfect)
        assertEquals(100, path(stream(bitPerfect = null)).score)
    }

    @Test fun eachRatingComesFromTheServersDelivery() {
        AudioQuality.entries.forEach { quality ->
            assertEquals(quality, path(stream(outputQuality = quality)).rating)
        }
    }

    @Test fun onThisDeviceHiResNeedsAHiResOutput() {
        val hiRes = stream(FLAC_24_48, inputQuality = AudioQuality.HI_RES)
        assertEquals(AudioQuality.HI_RES, path(hiRes).rating)
        assertEquals(AudioQuality.LOSSLESS, path(hiRes, local(output = OutputFormat(48000, 16, fromDevice = true))).rating)
        assertEquals(AudioQuality.LOSSLESS, path(hiRes, local(output = OutputFormat(48000, null, fromDevice = false))).rating)
        assertEquals(AudioQuality.LOSSLESS, path(hiRes, local(output = null)).rating)
        assertEquals(AudioQuality.HI_RES, path(hiRes, local(output = OutputFormat(48000, 24, fromDevice = true))).rating)
        assertEquals(AudioQuality.LOSSLESS, path(hiRes, local(output = OutputFormat(96000, null, fromDevice = false))).rating)
        val hiRate = stream(AudioFormat("flac", 96000, 16), inputQuality = AudioQuality.HI_RES)
        assertEquals(AudioQuality.HI_RES, path(hiRate, local(output = OutputFormat(96000, 16, fromDevice = true))).rating)
        assertEquals(AudioQuality.LOSSLESS, path(hiRate, local(output = OutputFormat(48000, 24, fromDevice = true))).rating)
    }

    @Test fun matchedPcmMeansTheServerDidTheOneConversion() {
        val pcm = AudioFormat("s16le", 48000, 16)
        val path = path(stream(FLAC_16_44, delivered = pcm, bitPerfect = false), local(output = OutputFormat(48000, 16, fromDevice = true)))
        assertEquals(listOf(RESAMPLED), path.reasons())
        assertEquals(85, path.score)
        val output = path.outputStage()
        assertTrue(output.matchedByServer)
        assertFalse(output.resampled)
        assertFalse(output.depthReduced)
        assertEquals(OutputFormat(48000, 16, fromDevice = true), output.output)
    }

    @Test fun cd44kDeliveredIntoA48kOutputIsResampledOnThisDevice() {
        val path = path(stream(), local(output = OutputFormat(48000, 16, fromDevice = true)))
        assertEquals(listOf(OUTPUT_RESAMPLED), path.reasons())
        assertEquals(85, path.score)
        assertTrue(path.outputStage().resampled)
        assertFalse(path.outputStage().matchedByServer)
        assertFalse(path.bitPerfect)
        assertTrue(path.outputStage().deliveredBitPerfect)
        assertEquals(true, path.stages.filterIsInstance<PathStage.Delivery>().single().bitPerfect)
    }

    @Test fun twentyFourBitIntoASixteenBitOutputIsReducedOnThisDevice() {
        val path = path(
            stream(FLAC_24_48, inputQuality = AudioQuality.HI_RES),
            local(output = OutputFormat(48000, 16, fromDevice = true), decoded = StreamQualityInfo("FLAC", 48000, 24)),
        )
        assertEquals(listOf(OUTPUT_REDUCED_DEPTH), path.reasons())
        assertEquals(90, path.score)
        assertTrue(path.outputStage().depthReduced)
        assertFalse(path.outputStage().resampled)
        assertFalse(path.bitPerfect)
        assertTrue(path.outputStage().deliveredBitPerfect)
    }

    @Test fun aFloatOrWiderContainerIsNotDepthToLose() {
        val float = AudioFormat("f32le", 44100, 32)
        val path = path(stream(FLAC_16_44, delivered = float), local(output = OutputFormat(44100, 16, fromDevice = true)))
        assertEquals(100, path.score)
        assertFalse(path.outputStage().depthReduced)
        val wider = path(stream(FLAC_16_44, delivered = AudioFormat("s24le", 44100, 24)), local(output = OutputFormat(44100, 16, fromDevice = true)))
        assertEquals(emptyList(), wider.reasons())
        val fromHiRes = path(stream(FLAC_24_44, delivered = float, inputQuality = AudioQuality.HI_RES), local(output = OutputFormat(44100, 16, fromDevice = true)))
        assertEquals(listOf(OUTPUT_REDUCED_DEPTH), fromHiRes.reasons())
    }

    @Test fun anUnknownOutputClaimsNothing() {
        val unknown = path(stream(), local(output = null))
        assertEquals(100, unknown.score)
        assertNull(unknown.outputStage().output)
        assertFalse(unknown.outputStage().resampled)
        assertFalse(unknown.outputStage().depthReduced)
        assertFalse(unknown.outputStage().matchedByServer)
        val depthNotReported = path(stream(FLAC_24_48, inputQuality = AudioQuality.HI_RES), local(output = OutputFormat(48000, null, fromDevice = false)))
        assertEquals(100, depthNotReported.score)
        assertFalse(depthNotReported.outputStage().depthReduced)
    }

    @Test fun bitPerfectOnThisDeviceNeedsAnOutputThatIsSeenToKeepTheSamples() {
        val unknown = path(stream(), local(output = null))
        assertFalse(unknown.bitPerfect)
        assertTrue(unknown.outputStage().deliveredBitPerfect)

        val deepIntoUnreportedDepth = path(stream(FLAC_24_48, inputQuality = AudioQuality.HI_RES), local(output = OutputFormat(48000, null, fromDevice = false)))
        assertFalse(deepIntoUnreportedDepth.bitPerfect)
        assertTrue(deepIntoUnreportedDepth.outputStage().deliveredBitPerfect)

        val cdIntoUnreportedDepth = path(stream(FLAC_16_44), local(output = OutputFormat(44100, null, fromDevice = false)))
        assertTrue(cdIntoUnreportedDepth.bitPerfect)
        val cdAsFloatIntoUnreportedDepth = path(stream(FLAC_16_44, delivered = AudioFormat("f32le", 44100, 32)), local(output = OutputFormat(44100, null, fromDevice = false)))
        assertTrue(cdAsFloatIntoUnreportedDepth.bitPerfect)
    }

    @Test fun thisDeviceSaysWhyItIsNotBitPerfect() {
        assertEquals(emptyList(), path(stream(), local()).bitPerfectBreaks)
        assertEquals(listOf(BitPerfectBreak.OUTPUT_NOT_DETECTED, BitPerfectBreak.VOLUME_BELOW_FULL), path(stream(), local(output = null, volume = 80)).bitPerfectBreaks)
        assertEquals(listOf(BitPerfectBreak.OUTPUT_RESAMPLES), path(stream(), local(output = OutputFormat(48000, 16, fromDevice = true))).bitPerfectBreaks)
        assertEquals(
            listOf(BitPerfectBreak.OUTPUT_REDUCES_DEPTH),
            path(stream(FLAC_24_48, inputQuality = AudioQuality.HI_RES), local(output = OutputFormat(48000, 16, fromDevice = true))).bitPerfectBreaks,
        )
        assertEquals(
            listOf(BitPerfectBreak.OUTPUT_DEPTH_UNREPORTED),
            path(stream(FLAC_24_48, inputQuality = AudioQuality.HI_RES), local(output = OutputFormat(48000, null, fromDevice = false))).bitPerfectBreaks,
        )
        assertEquals(listOf(BitPerfectBreak.MUTED), path(stream(), local(muted = true)).bitPerfectBreaks)
        assertEquals(emptyList(), path(stream(), null).bitPerfectBreaks)
    }

    @Test fun withNoDeliveredFormatADeepDecodeIntoAnUnreportedDepthIsAReason() {
        val path = path(
            stream(FLAC_24_48, delivered = null, inputQuality = AudioQuality.HI_RES),
            local(output = OutputFormat(48000, null, fromDevice = false), decoded = StreamQualityInfo("FLAC", 48000, 24)),
        )
        assertFalse(path.bitPerfect)
        assertTrue(path.outputStage().deliveredBitPerfect)
        assertEquals(listOf(BitPerfectBreak.OUTPUT_DEPTH_UNREPORTED), path.bitPerfectBreaks)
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

    @Test fun aLosslessPathWithNothingAgainstItIsBitPerfect() {
        assertEquals(PathVerdict.BIT_PERFECT, path(stream()).verdict)
        assertEquals(emptyList(), path(stream()).reasons)
        assertEquals(PathVerdict.BIT_PERFECT, path(stream(), local()).verdict)
        assertEquals(AudioQuality.LOSSLESS, path(stream()).sourceQuality)
        val cdIntoUnreportedDepth = local(output = OutputFormat(44100, null, fromDevice = false))
        assertEquals(PathVerdict.BIT_PERFECT, path(stream(), cdIntoUnreportedDepth).verdict)
        assertEquals(PathVerdict.BIT_PERFECT, path(stream(delivered = AudioFormat("f32le", 44100, 32)), cdIntoUnreportedDepth).verdict)
    }

    @Test fun levelChangesAreExcellent() {
        val gain = Normalization(NormalizationMode.MEASUREMENT_ONLY, appliedGainDb = -5.8)
        val live = Normalization(NormalizationMode.DYNAMIC, appliedGainDb = null)
        assertVerdict(PathVerdict.EXCELLENT, path(stream(queue = UNTOUCHED.copy(normalization = gain), bitPerfect = false)), Reason.Normalisation)
        assertVerdict(PathVerdict.EXCELLENT, path(stream(queue = UNTOUCHED.copy(normalization = live), bitPerfect = false)), Reason.Normalisation)
        listOf(CrossfadeMode.STANDARD_CROSSFADE, CrossfadeMode.SMART_CROSSFADE).forEach {
            assertVerdict(PathVerdict.EXCELLENT, path(stream(queue = UNTOUCHED.copy(crossfadeMode = it), bitPerfect = false)), Reason.Crossfade)
        }
        assertVerdict(PathVerdict.EXCELLENT, path(stream(), local(volume = 80)), Reason.InAppVolume(80))
        assertVerdict(PathVerdict.EXCELLENT, path(stream(), local(muted = true)), Reason.Muted)
    }

    @Test fun aLastStepThatCannotBeConfirmedIsExcellent() {
        assertVerdict(PathVerdict.EXCELLENT, path(stream(), local(output = null)), Reason.OutputNotDetected)
        assertVerdict(
            PathVerdict.EXCELLENT,
            path(stream(FLAC_24_48, inputQuality = AudioQuality.HI_RES), local(output = OutputFormat(48000, null, fromDevice = false))),
            Reason.OutputDepthUnreported,
        )
        listOf(null, false).forEach { assertVerdict(PathVerdict.EXCELLENT, path(stream(bitPerfect = it)), Reason.ServerUnconfirmed) }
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
        assertVerdict(PathVerdict.GOOD, path(stream(), local(output)), Reason.OutputResampled(44100, 48000))
        val deep = stream(FLAC_24_48, inputQuality = AudioQuality.HI_RES)
        assertVerdict(PathVerdict.GOOD, path(deep, local(output)), Reason.OutputReducedDepth(24, 16))
        val asFloat = stream(FLAC_24_44, delivered = AudioFormat("f32le", 44100, 32), inputQuality = AudioQuality.HI_RES)
        assertVerdict(PathVerdict.GOOD, path(asFloat, local()), Reason.OutputReducedDepth(24, 16))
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
            Reason.LossyDelivery(FormatParts("AAC", lossless = false, sampleRate = 44100, bitRate = 256)),
        )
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
    }

    @Test fun theWorstReasonDecidesHoweverManyThereAre() {
        val levels = listOf(Reason.Normalisation, Reason.Crossfade, Reason.InAppVolume(10), Reason.Muted, Reason.OutputNotDetected)
        assertEquals(PathVerdict.BIT_PERFECT, verdictOf(emptyList()))
        assertEquals(PathVerdict.EXCELLENT, verdictOf(levels))
        assertEquals(PathVerdict.GOOD, verdictOf(levels + Reason.Dsp + Reason.Resampled(96000, 48000)))
        assertEquals(PathVerdict.FAIR, verdictOf(levels + Reason.Dsp + Reason.LossySource(320, PathVerdict.FAIR)))
        assertEquals(PathVerdict.POOR, verdictOf(listOf(Reason.LossySource(96, PathVerdict.POOR)) + levels))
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
            assertEquals(emptyList(), it.reasons)
        }
    }
}
