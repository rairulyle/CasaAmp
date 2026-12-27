package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.audio.FormatParts
import com.skullpluggery.casaamp.core.audio.LocalStage
import com.skullpluggery.casaamp.core.audio.NotBitPerfectReason
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.PathVerdict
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
    channel: String? = null,
    chain: Boolean = true,
) = StreamDetails(
    provider = "qobuz--a",
    audioFormat = source,
    audioProcessing = if (chain) AudioProcessing(AudioFidelity(quality, null), queue, listOf(OutputDetails(listOf("living"), dsp, delivered, AudioFidelity(quality, bitPerfect), channel))) else null,
)

private fun thisDevice(output: OutputFormat?, volume: Int = 100) = LocalStage(StreamQualityInfo("FLAC", 44100, 16), output, volume, muted = false)

private fun sheet(stream: StreamDetails, local: LocalStage? = null) = pathSheetOf(audioPathOf(stream, "living", "living", local, names)!!, EnglishStrings)

private fun PathSheet.facts(heading: String) = stages.single { it.heading == heading }.facts.associate { it.label to it.value }

class AudioPathRowsTest {
    @Test fun anUntouchedLosslessStreamToAnotherSpeaker() {
        val sheet = sheet(stream())
        assertEquals("Bit-perfect", sheet.verdict)
        assertEquals("Lossless source", sheet.source)
        assertEquals("Nothing changes the audio between the source and the speaker, as far as CasaAmp can see.", sheet.summary)
        assertEquals(listOf("Source", "Music Assistant", "Delivery"), sheet.stages.map { it.heading })
        assertEquals(mapOf("Format" to "FLAC · 16-bit · 44.1\u00A0kHz", "From" to "Qobuz", "Quality" to "Lossless"), sheet.facts("Source"))
        assertEquals(
            mapOf("Processing" to "PCM · 16-bit · 44.1\u00A0kHz", "Normalisation" to "\u2014", "Crossfade" to "Off", "Speed" to "\u2014", "DSP" to "Off"),
            sheet.facts("Music Assistant"),
        )
        assertEquals(mapOf("Format" to "FLAC · 16-bit · 44.1\u00A0kHz", "Quality" to "Lossless", "Bit-perfect" to "Yes"), sheet.facts("Delivery"))
        assertEquals(emptyList(), sheet.reasons)
        assertNull(sheet.closing)
    }

    @Test fun withoutAChainTheHeadingSaysSoAndOnlyTheSourceIsListed() {
        val sheet = sheet(stream(chain = false))
        assertEquals("Not enough information", sheet.verdict)
        assertNull(sheet.source)
        assertNull(sheet.summary)
        assertEquals(emptyList(), sheet.reasons)
        assertEquals(listOf("Source"), sheet.stages.map { it.heading })
    }

    @Test fun aResampledProcessedPathListsWhatChangesTheAudio() {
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
            sheet.facts("Music Assistant"),
        )
        assertEquals("96\u00A0kHz \u2192 48\u00A0kHz", sheet.facts("Delivery")["Resampled"])
        assertEquals("No", sheet.facts("Delivery")["Bit-perfect"])
        assertNull(sheet.summary)
        assertEquals(
            listOf(
                "Resampled 96\u00A0kHz \u2192 48\u00A0kHz by Music Assistant",
                "DSP in Music Assistant",
                "Volume normalisation in Music Assistant",
                "Crossfade in Music Assistant",
            ),
            sheet.reasons,
        )
        assertEquals("Good", sheet.verdict)
        assertEquals("Hi-res lossless source", sheet.source)
    }

    @Test fun onThisDeviceAResamplingOutputIsNamed() {
        val sheet = sheet(stream(), thisDevice(OutputFormat(48000, 16, fromDevice = true)))
        assertEquals(listOf("Source", "Music Assistant", "Delivery", "Decoder", "Volume", "Output"), sheet.stages.map { it.heading })
        assertEquals(mapOf("Output" to "48\u00A0kHz · 16-bit", "Resampled" to "44.1\u00A0kHz \u2192 48\u00A0kHz"), sheet.facts("Output"))
        assertEquals(mapOf("Decodes" to "FLAC · 16-bit · 44.1\u00A0kHz"), sheet.facts("Decoder"))
        assertEquals(mapOf("In-app volume" to "100%"), sheet.facts("Volume"))
        assertEquals("Good", sheet.verdict)
        assertEquals(listOf("Resampled 44.1\u00A0kHz \u2192 48\u00A0kHz by this device's output"), sheet.reasons)
        assertEquals(
            "After this device decodes the stream, Android's mixer and the sync correction can still change samples. CasaAmp can't see that part.",
            sheet.closing,
        )
    }

    @Test fun onThisDeviceAnUnseenOutputIsNeverCalledBitPerfect() {
        val sheet = sheet(stream(), thisDevice(output = null, volume = 80))
        assertEquals(mapOf("Output" to "Not detected"), sheet.facts("Output"))
        assertEquals(mapOf("In-app volume" to "80%"), sheet.facts("Volume"))
        assertEquals("Excellent", sheet.verdict)
        assertEquals(listOf("Volume at 80% on this device", "This device's output isn't detected"), sheet.reasons)
        val deep = sheet(stream(FLAC_24_96, quality = AudioQuality.HI_RES), thisDevice(OutputFormat(96000, null, fromDevice = false)))
        assertEquals(mapOf("Output" to "96\u00A0kHz, bit depth not reported"), deep.facts("Output"))
        assertEquals(listOf("This device's output doesn't report its bit depth"), deep.reasons)
    }

    @Test fun theServerStageNamesTheChannelsASpeakerPlays() {
        assertNull(sheet(stream()).facts("Music Assistant")["Channels"])
        val words = mapOf("FL" to "Left only", "FR" to "Right only", "ALL" to "Mixed to mono", "LFE" to "LFE")
        words.forEach { (channel, text) -> assertEquals(text, sheet(stream(channel = channel, bitPerfect = false)).facts("Music Assistant")["Channels"]) }
    }

    @Test fun aMatchedOutputSaysTheServerMadeTheOneConversion() {
        val pcm = AudioFormat("s16le", 48000, 16)
        val sheet = sheet(stream(delivered = pcm, bitPerfect = false), thisDevice(OutputFormat(48000, 16, fromDevice = true)))
        assertEquals("Music Assistant made the one conversion to this output.", sheet.stages.single { it.heading == "Output" }.note)
        assertEquals(mapOf("Output" to "48\u00A0kHz · 16-bit"), sheet.facts("Output"))
        assertEquals(listOf("Resampled 44.1\u00A0kHz \u2192 48\u00A0kHz by Music Assistant"), sheet.reasons)
    }

    @Test fun aLossySourceIsNamedByItsKindBesideTheVerdict() {
        val poor = sheet(stream(AudioFormat("mp3", 44100, 16, bitRate = 128), delivered = FLAC_16_44, quality = AudioQuality.LOW, bitPerfect = false))
        assertEquals("Poor" to "Lossy source", poor.verdict to poor.source)
        assertEquals(listOf("Lossy source (128\u00A0kbps)"), poor.reasons)
        val fair = sheet(stream(AudioFormat("ogg", 44100, 16, bitRate = 320), delivered = FLAC_16_44, quality = AudioQuality.STANDARD, bitPerfect = false))
        assertEquals("Fair" to "Lossy source", fair.verdict to fair.source)
    }

    @Test fun everyReasonHasItsOwnWords() {
        val words = mapOf(
            NotBitPerfectReason.LossySource(320, PathVerdict.FAIR) to "Lossy source (320\u00A0kbps)",
            NotBitPerfectReason.LossySource(null, PathVerdict.POOR) to "Lossy source",
            NotBitPerfectReason.LossyDelivery(FormatParts("AAC", lossless = false, sampleRate = 44100, bitRate = 256), PathVerdict.FAIR) to
                "Sent to the speaker in a lossy format (AAC · 44.1\u00A0kHz · 256\u00A0kbps)",
            NotBitPerfectReason.LossyDelivery(null, PathVerdict.FAIR) to "Sent to the speaker in a lossy format",
            NotBitPerfectReason.Resampled(96000, 48000) to "Resampled 96\u00A0kHz \u2192 48\u00A0kHz by Music Assistant",
            NotBitPerfectReason.ReducedDepth(24, 16) to "Bit depth reduced 24-bit \u2192 16-bit by Music Assistant",
            NotBitPerfectReason.ChannelsChanged(6, 2) to "Channels changed 6 \u2192 2 by Music Assistant",
            NotBitPerfectReason.ChannelRouting("FL") to "Only the left channel plays on this speaker",
            NotBitPerfectReason.ChannelRouting("FR") to "Only the right channel plays on this speaker",
            NotBitPerfectReason.ChannelRouting("ALL") to "Both channels mixed to mono by Music Assistant",
            NotBitPerfectReason.ChannelRouting("LFE") to "Only channel LFE plays on this speaker",
            NotBitPerfectReason.Dsp to "DSP in Music Assistant",
            NotBitPerfectReason.PlaybackSpeed(1.25) to "Playback speed 1.25× in Music Assistant",
            NotBitPerfectReason.Overlay to "Ambient sound mixed in by Music Assistant",
            NotBitPerfectReason.OutputResampled(44100, 48000) to "Resampled 44.1\u00A0kHz \u2192 48\u00A0kHz by this device's output",
            NotBitPerfectReason.OutputReducedDepth(24, 16) to "Bit depth reduced 24-bit \u2192 16-bit by this device's output",
            NotBitPerfectReason.Normalisation to "Volume normalisation in Music Assistant",
            NotBitPerfectReason.Crossfade to "Crossfade in Music Assistant",
            NotBitPerfectReason.VoiceOver to "Voice-over mixed in by Music Assistant",
            NotBitPerfectReason.InAppVolume(80) to "Volume at 80% on this device",
            NotBitPerfectReason.Muted to "Muted on this device",
            NotBitPerfectReason.ServerUnconfirmed to "Music Assistant doesn't report it as bit-perfect",
            NotBitPerfectReason.OutputNotDetected to "This device's output isn't detected",
            NotBitPerfectReason.OutputDepthUnreported to "This device's output doesn't report its bit depth",
        )
        words.forEach { (reason, text) -> assertEquals(text, reasonText(reason, EnglishStrings)) }
    }

    @Test fun theVerdictsAreFiveWords() {
        assertEquals(listOf("Bit-perfect", "Excellent", "Good", "Fair", "Poor"), PathVerdict.entries.map { EnglishStrings.get(verdictText(it)) })
    }
}
