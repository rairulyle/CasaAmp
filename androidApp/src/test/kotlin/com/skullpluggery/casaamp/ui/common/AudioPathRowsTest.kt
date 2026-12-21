package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.audio.LocalStage
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.audioPathOf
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
import kotlin.test.assertNull

private val names = ProviderNames(mapOf("qobuz--a" to "Qobuz"), emptyMap())
private val FLAC_16_44 = AudioFormat("flac", 44100, 16)
private val FLAC_24_96 = AudioFormat("flac", 96000, 24)
private val untouched = QueueProcessing(pcmFormat = AudioFormat("s16le", 44100, 16), crossfadeMode = CrossfadeMode.DISABLED)

private fun stream(
    source: AudioFormat? = FLAC_16_44,
    delivered: AudioFormat? = source,
    quality: AudioQuality = AudioQuality.LOSSLESS,
    bitPerfect: Boolean? = true,
    queue: QueueProcessing = untouched,
    dsp: DspDetails = DspDetails(DspState.DISABLED),
    chain: Boolean = true,
) = StreamDetails(
    provider = "qobuz--a",
    audioFormat = source,
    audioProcessing = if (chain) AudioProcessing(AudioFidelity(quality, null), queue, listOf(OutputDetails(listOf("living"), dsp, delivered, AudioFidelity(quality, bitPerfect)))) else null,
)

private fun thisDevice(output: OutputFormat?, volume: Int = 100) = LocalStage(StreamQualityInfo("FLAC", 44100, 16), output, volume, muted = false)

private fun sheet(stream: StreamDetails, local: LocalStage? = null) = pathSheetOf(audioPathOf(stream, "living", "living", local, names)!!, EnglishStrings)

private fun PathSheet.facts(kind: StageKind) = stages.single { it.kind == kind }.facts.associate { it.label to it.value }

class AudioPathRowsTest {
    @Test fun anUntouchedLosslessStreamToAnotherSpeaker() {
        val sheet = sheet(stream())
        assertEquals("100", sheet.score)
        assertEquals("Lossless", sheet.rating)
        assertEquals("Bit-perfect up to this speaker", sheet.verdict)
        assertEquals(listOf("Source", "Music Assistant", "Delivery"), sheet.stages.map { it.heading })
        assertEquals(mapOf("Format" to "FLAC · 16-bit · 44.1\u00A0kHz", "From" to "Qobuz", "Quality" to "Lossless"), sheet.facts(StageKind.SOURCE))
        assertEquals(
            mapOf("Processing" to "PCM · 16-bit · 44.1\u00A0kHz", "Normalisation" to "\u2014", "Crossfade" to "Off", "Speed" to "\u2014", "DSP" to "Off"),
            sheet.facts(StageKind.SERVER),
        )
        assertEquals(mapOf("Format" to "FLAC · 16-bit · 44.1\u00A0kHz", "Quality" to "Lossless", "Bit-perfect" to "Yes"), sheet.facts(StageKind.DELIVERY))
        assertEquals(emptyList(), sheet.deductions)
        assertEquals("What happens inside the speaker isn't visible to CasaAmp.", sheet.closing)
    }

    @Test fun noChainShowsADashAndOnlyTheSource() {
        val sheet = sheet(stream(chain = false))
        assertEquals("\u2014", sheet.score)
        assertEquals("Not enough information", sheet.rating)
        assertNull(sheet.verdict)
        assertEquals(listOf(StageKind.SOURCE), sheet.stages.map { it.kind })
    }

    @Test fun aResampledProcessedPathListsWhatWasDoneAndWhatItCost() {
        val queue = untouched.copy(
            pcmFormat = AudioFormat("f32le", 96000, 32),
            normalization = Normalization(NormalizationMode.MEASUREMENT_ONLY, appliedGainDb = -6.2),
            crossfadeMode = CrossfadeMode.STANDARD_CROSSFADE,
            playbackSpeed = 1.0,
        )
        val dsp = DspDetails(DspState.ENABLED, outputGain = -2.0, filters = listOf(DspFilter(DspFilterType.PARAMETRIC_EQ)))
        val sheet = sheet(stream(FLAC_24_96, delivered = AudioFormat("flac", 48000, 24), quality = AudioQuality.HI_RES, bitPerfect = false, queue = queue, dsp = dsp))
        assertEquals(
            mapOf(
                "Processing" to "PCM · 32-bit float · 96\u00A0kHz",
                "Normalisation" to "Measured loudness, \u22126.2 dB",
                "Crossfade" to "Standard",
                "Speed" to "1×",
                "DSP" to "Parametric EQ, output gain \u22122.0 dB",
            ),
            sheet.facts(StageKind.SERVER),
        )
        assertEquals("96\u00A0kHz \u2192 48\u00A0kHz", sheet.facts(StageKind.DELIVERY)["Resampled"])
        assertEquals("No", sheet.facts(StageKind.DELIVERY)["Bit-perfect"])
        assertNull(sheet.verdict)
        assertEquals(
            listOf(
                PathFactRow("Sample rate changed by Music Assistant", "\u221215"),
                PathFactRow("DSP active", "\u221210"),
                PathFactRow("Volume normalisation", "\u22125"),
                PathFactRow("Crossfade", "\u22123"),
            ),
            sheet.deductions,
        )
        assertEquals("67", sheet.score)
    }

    @Test fun onThisDeviceAResamplingOutputIsNamedAndTheVerdictSaysWhereBitPerfectEnds() {
        val sheet = sheet(stream(), thisDevice(OutputFormat(48000, 16, fromDevice = true)))
        assertEquals(listOf("Source", "Music Assistant", "Delivery", "Decoder", "Volume", "Output"), sheet.stages.map { it.heading })
        assertEquals(mapOf("Output" to "48\u00A0kHz · 16-bit", "Resampled" to "44.1\u00A0kHz \u2192 48\u00A0kHz"), sheet.facts(StageKind.OUTPUT))
        assertEquals(mapOf("Decodes" to "FLAC · 16-bit · 44.1\u00A0kHz"), sheet.facts(StageKind.DECODER))
        assertEquals(mapOf("In-app volume" to "100%"), sheet.facts(StageKind.VOLUME))
        assertEquals("Music Assistant delivers it bit-perfect to this device, then its output resamples", sheet.verdict)
        assertEquals(listOf(PathFactRow("This device's output resamples", "\u221215")), sheet.deductions)
        assertEquals("85", sheet.score)
        assertEquals(
            "After this device decodes the stream, Android's mixer and the sync correction can still change samples. CasaAmp can't see that part.",
            sheet.closing,
        )
    }

    @Test fun onThisDeviceAnUnseenOutputIsNeverCalledBitPerfect() {
        val sheet = sheet(stream(), thisDevice(output = null, volume = 80))
        assertEquals(mapOf("Output" to "Not detected"), sheet.facts(StageKind.OUTPUT))
        assertEquals(mapOf("In-app volume" to "80%"), sheet.facts(StageKind.VOLUME))
        assertEquals("Music Assistant delivers it bit-perfect to this device, then its output isn't detected, its volume is below 100%", sheet.verdict)
        val deep = sheet(stream(FLAC_24_96, quality = AudioQuality.HI_RES), thisDevice(OutputFormat(96000, null, fromDevice = false)))
        assertEquals(mapOf("Output" to "96\u00A0kHz, bit depth not reported"), deep.facts(StageKind.OUTPUT))
        assertEquals("Music Assistant delivers it bit-perfect to this device, then its output doesn't report its bit depth", deep.verdict)
    }

    @Test fun aMatchedOutputSaysTheServerMadeTheOneConversion() {
        val pcm = AudioFormat("s16le", 48000, 16)
        val sheet = sheet(stream(delivered = pcm, bitPerfect = false), thisDevice(OutputFormat(48000, 16, fromDevice = true)))
        assertEquals("Music Assistant made the one conversion to this output.", sheet.stages.single { it.kind == StageKind.OUTPUT }.note)
        assertEquals(mapOf("Output" to "48\u00A0kHz · 16-bit"), sheet.facts(StageKind.OUTPUT))
        assertNull(sheet.verdict)
    }

    @Test fun theDeductionsAddUpToTheScore() {
        val lossy = sheet(stream(AudioFormat("mp3", 44100, 16, bitRate = 128), delivered = FLAC_16_44, quality = AudioQuality.LOW, bitPerfect = false))
        assertEquals(listOf(PathFactRow("Lossy source below 256 kbps", "\u221250")), lossy.deductions)
        assertEquals("50", lossy.score)
        assertEquals("Low quality", lossy.rating)
    }

    @Test fun withNoDeliveredFormatTheVerdictStillSaysWhy() {
        val sheet = sheet(
            stream(AudioFormat("flac", 48000, 24), delivered = null, quality = AudioQuality.HI_RES),
            LocalStage(StreamQualityInfo("FLAC", 48000, 24), OutputFormat(48000, null, fromDevice = false), 100, muted = false),
        )
        assertEquals("Music Assistant delivers it bit-perfect to this device, then its output doesn't report its bit depth", sheet.verdict)
    }

    @Test fun noScoreMeansNoBitPerfectClaim() {
        val sheet = sheet(StreamDetails("qobuz--a", FLAC_16_44, AudioProcessing(AudioFidelity(AudioQuality.LOSSLESS, null), null, listOf(OutputDetails(listOf("living"), null, FLAC_16_44, AudioFidelity(AudioQuality.LOSSLESS, true))))))
        assertEquals("\u2014", sheet.score)
        assertNull(sheet.verdict)
    }
}
