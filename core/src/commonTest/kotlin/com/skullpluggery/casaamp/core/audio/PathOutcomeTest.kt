package com.skullpluggery.casaamp.core.audio

import com.skullpluggery.casaamp.core.audio.NotBitPerfectReason as Reason
import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.AudioQuality
import com.skullpluggery.casaamp.core.model.CrossfadeMode
import com.skullpluggery.casaamp.core.model.DspDetails
import com.skullpluggery.casaamp.core.model.DspState
import com.skullpluggery.casaamp.core.model.Normalization
import com.skullpluggery.casaamp.core.model.NormalizationMode
import com.skullpluggery.casaamp.core.model.QueueProcessing
import com.skullpluggery.casaamp.core.model.StreamDetails
import com.skullpluggery.casaamp.core.model.StreamQualityInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private val untouched = QueueProcessing(pcmFormat = AudioFormat("s16le", 44100, 16), crossfadeMode = CrossfadeMode.DISABLED)
private val leveled = untouched.copy(normalization = Normalization(NormalizationMode.MEASUREMENT_ONLY, appliedGainDb = -6.2))
private val mp3 = AudioFormat("mp3", 44100, 16, bitRate = 320)
private val opus = AudioFormat("opus", 48000, 16)
private val dtsHd = AudioFormat("dtshd", 48000, 24)
private val lossy = setOf(PathOutcome.LOSSY_SOURCE, PathOutcome.LOSSY_DELIVERY, PathOutcome.LOSSY_BLUETOOTH)

private fun output(rate: Int = 44100, depth: Int? = 16, route: OutputRoute? = null) = OutputFormat(rate, depth, true, OutputDevice(null, route, null, null))

private fun here(output: OutputFormat? = output(), volume: Int = 100, decoded: StreamQualityInfo? = null) = LocalStage(decoded, output, volume, muted = false, timingAdjusted = true)

private fun path(stream: StreamDetails, local: LocalStage? = null) = audioPathOf(stream, "living", "living", local, NAMES)!!

private fun assertOutcome(outcome: PathOutcome, decidedBy: Reason?, path: AudioPath) = assertEquals(outcome to decidedBy, path.outcome to path.decidedBy)

class PathOutcomeTest {
    @Test fun nothingAgainstALosslessPathIsBitPerfect() {
        assertOutcome(PathOutcome.BIT_PERFECT, null, path(stream()))
        assertOutcome(PathOutcome.BIT_PERFECT, null, path(stream(FLAC_24_96, inputQuality = AudioQuality.HI_RES)))
    }

    @Test fun whatIsOnlyTimedOrNotConfirmedIsLossless() {
        assertOutcome(PathOutcome.LOSSLESS, Reason.TimingAdjusted, path(stream(), here()))
        assertOutcome(PathOutcome.LOSSLESS, Reason.ServerUnconfirmed, path(stream(bitPerfect = null)))
        assertOutcome(PathOutcome.LOSSLESS, Reason.OutputNotDetected, path(stream(), here(output = null)))
    }

    @Test fun whatChangesTheSamplesAloneIsAdjusted() {
        assertOutcome(PathOutcome.ADJUSTED, Reason.Normalisation, path(stream(queue = leveled)))
        assertOutcome(PathOutcome.ADJUSTED, Reason.Dsp, path(stream(queue = leveled, dsp = DspDetails(DspState.ENABLED, outputGain = -2.0))))
        assertOutcome(PathOutcome.ADJUSTED, Reason.InAppVolume(80), path(stream(bitPerfect = null), here(volume = 80)))
    }

    @Test fun anotherRateOrDepthIsConvertedWhateverElseIsDone() {
        assertOutcome(PathOutcome.CONVERTED, Reason.Resampled(96000, 48000), path(stream(FLAC_24_96, FLAC_24_48, AudioQuality.HI_RES, queue = leveled)))
        assertOutcome(PathOutcome.CONVERTED, Reason.OutputResampled(44100, 48000), path(stream(dsp = DspDetails(DspState.ENABLED, outputGain = -2.0)), here(output(48000))))
        assertOutcome(PathOutcome.CONVERTED, Reason.OutputReducedDepth(24, 16), path(stream(FLAC_24_44, inputQuality = AudioQuality.HI_RES), here()))
    }

    @Test fun theFirstLossyStepDecides() {
        val source = path(stream(mp3, FLAC_16_44, AudioQuality.STANDARD))
        assertOutcome(PathOutcome.LOSSY_SOURCE, Reason.LossySource(320, PathVerdict.FAIR), source)
        assertEquals(PathOutcome.LOSSY_SOURCE, path(stream(mp3, opus, AudioQuality.STANDARD), here(output(route = OutputRoute.BLUETOOTH))).outcome)
        val delivery = Reason.LossyDelivery(FormatParts("OPUS", lossless = false, sampleRate = 48000), PathVerdict.FAIR)
        assertOutcome(PathOutcome.LOSSY_DELIVERY, delivery, path(stream(delivered = opus, outputQuality = AudioQuality.UNKNOWN), here(output(route = OutputRoute.BLUETOOTH))))
        assertOutcome(PathOutcome.LOSSY_BLUETOOTH, Reason.Bluetooth, path(stream(), here(output(route = OutputRoute.BLUETOOTH))))
    }

    @Test fun whatTheServerDoesNotDescribeSaysOnlyWhatIsKnown() {
        assertOutcome(PathOutcome.LOSSLESS_SOURCE, null, path(stream(withChain = false)))
        assertOutcome(PathOutcome.LOSSY_SOURCE, null, path(stream(mp3, withChain = false)))
        assertOutcome(PathOutcome.LOSSY_BLUETOOTH, null, path(stream(withChain = false), here(output(route = OutputRoute.BLUETOOTH))))
        assertOutcome(PathOutcome.UNKNOWN, null, path(stream(dtsHd, withChain = false)))
        assertOutcome(PathOutcome.UNKNOWN, null, path(stream(source = null, withChain = false)))
    }

    /* The server never rates what it sends below its formats and its source, so a lossless path it rates lossy is left out. */
    @Test fun theOutcomeAndTheBadgeNeverDisagree() {
        val sources = listOf(FLAC_16_44, FLAC_24_96, DSD_64, mp3, AudioFormat("mulaw", 8000, 16))
        val sent = listOf(FLAC_16_44, FLAC_24_48, opus, mp3)
        val rated = listOf(AudioQuality.UNKNOWN, AudioQuality.LOW, AudioQuality.STANDARD, AudioQuality.LOSSLESS, AudioQuality.HI_RES)
        val places = listOf(null, here(), here(output = null), here(output(48000, 24)), here(output(route = OutputRoute.BLUETOOTH)), here(decoded = StreamQualityInfo("OPUS", 48000, 16)))
        val paths = sources.flatMap { source ->
            sent.flatMap { to -> rated.flatMap { input -> rated.flatMap { output -> places.map { path(stream(source, to, input, output), it) } } } } +
                places.map { path(stream(source, withChain = false), it) }
        }
        paths.forEach { path ->
            val tier = path.line?.tier
            if (path.outcome in lossy || path.outcome == PathOutcome.UNKNOWN) assertNull(tier, "$path")
        }
        paths.filter { it.outcome !in lossy && it.outcome != PathOutcome.UNKNOWN && it.stages.filterIsInstance<PathStage.Delivery>().none { sent -> sent.quality in listOf(AudioQuality.LOW, AudioQuality.STANDARD) } }
            .forEach { assertNotNull(it.line?.tier, "$it") }
    }
}
