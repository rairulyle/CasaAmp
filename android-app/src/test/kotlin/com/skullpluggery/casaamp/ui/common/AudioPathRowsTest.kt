package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.audio.FormatParts
import com.skullpluggery.casaamp.core.audio.LocalStage
import com.skullpluggery.casaamp.core.audio.NotBitPerfectReason
import com.skullpluggery.casaamp.core.audio.OutputDevice
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.OutputRoute
import com.skullpluggery.casaamp.core.audio.PathFix
import com.skullpluggery.casaamp.core.audio.PathVerdict
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.audio.ServerSetting
import com.skullpluggery.casaamp.core.audio.SpeakerCodec
import com.skullpluggery.casaamp.core.audio.SpeakerRequest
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
import com.skullpluggery.casaamp.core.model.OutputProtocol
import com.skullpluggery.casaamp.core.model.Player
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
    inputQuality: AudioQuality = quality,
    bitPerfect: Boolean? = true,
    queue: QueueProcessing = untouched,
    dsp: DspDetails = DspDetails(DspState.DISABLED),
    channel: String? = null,
    chain: Boolean = true,
) = StreamDetails(
    provider = "qobuz--a",
    audioFormat = source,
    audioProcessing = if (chain) AudioProcessing(AudioFidelity(inputQuality, null), queue, listOf(OutputDetails(listOf("living"), dsp, delivered, AudioFidelity(quality, bitPerfect), channel))) else null,
)

private fun thisDevice(output: OutputFormat?, volume: Int = 100) = LocalStage(StreamQualityInfo("FLAC", 44100, 16), output, volume, muted = false)

private fun sheet(stream: StreamDetails, local: LocalStage? = null, speaker: Player? = null) =
    pathSheetOf(audioPathOf(stream, "living", "living", local, names, speaker)!!, EnglishStrings)

private fun PathSheet.facts(heading: String) = stages.single { it.heading == heading }.facts.associate { row ->
    row.label to when (row) {
        is PathFactRow.Words -> row.value
        is PathFactRow.Quality -> row.value
    }
}

private val lossless = QualityClass.Badge(QualityTier.LOSSLESS)
private val hiRes = QualityClass.Badge(QualityTier.HI_RES)
private val lossy = QualityClass.Word("Lossy")

class AudioPathRowsTest {
    @Test fun anUntouchedLosslessStreamToAnotherSpeaker() {
        val sheet = sheet(stream())
        assertEquals("Bit-perfect", sheet.verdict)
        assertEquals(emptyList(), sheet.changes.map { it.text })
        assertEquals(listOf("Input", "Music Assistant", "Delivery"), sheet.stages.map { it.heading })
        assertEquals(mapOf("Format" to "FLAC · 44.1\u00A0kHz · 16-bit", "From" to "Qobuz", "Quality" to lossless), sheet.facts("Input"))
        assertEquals(mapOf<String, Any>("Format" to "PCM · 44.1\u00A0kHz · 16-bit"), sheet.facts("Music Assistant"))
        assertEquals(mapOf("Format" to "FLAC · 44.1\u00A0kHz · 16-bit", "Quality" to lossless), sheet.facts("Delivery"))
    }

    @Test fun withoutAChainTheHeadingSaysSoAndOnlyTheSourceIsListed() {
        val sheet = sheet(stream(chain = false))
        assertEquals("Not enough information", sheet.verdict)
        assertEquals(emptyList(), sheet.changes.map { it.text })
        assertEquals(listOf("Input"), sheet.stages.map { it.heading })
    }

    @Test fun theStagesSayWhatTheChangesDoNot() {
        val queue = untouched.copy(
            pcmFormat = AudioFormat("f32le", 96000, 32),
            normalization = Normalization(NormalizationMode.MEASUREMENT_ONLY, appliedGainDb = -6.2),
            crossfadeMode = CrossfadeMode.STANDARD_CROSSFADE,
            playbackSpeed = 1.25,
            overlayActive = true,
        )
        val dsp = DspDetails(DspState.ENABLED, outputGain = -2.0, filters = listOf(DspFilter(DspFilterType.PARAMETRIC_EQ)))
        val sheet = sheet(stream(FLAC_24_96, delivered = AudioFormat("flac", 48000, 24), quality = AudioQuality.HI_RES, bitPerfect = false, queue = queue, dsp = dsp, channel = "FL"))
        assertEquals("Fair", sheet.verdict)
        assertEquals(
            listOf("96 \u2192 48\u00A0kHz", "Source channel: Left", "DSP", "Speed 1.25×", "Ambient sound", "Normalization", "Crossfade"),
            sheet.changes.map { it.text },
        )
        assertEquals(
            mapOf<String, Any>(
                "Format" to "32-bit float PCM · 96\u00A0kHz",
                "Normalization" to "Measured · \u22126.2 dB",
                "Crossfade" to "Standard",
                "DSP" to "Parametric EQ, Output Gain (\u22122 dB)",
            ),
            sheet.facts("Music Assistant"),
        )
        assertEquals(mapOf("Format" to "FLAC · 48\u00A0kHz · 24-bit", "Quality" to hiRes), sheet.facts("Delivery"))
    }

    @Test fun whatTheSourceAppliedNamesIt() {
        val queue = untouched.copy(normalization = Normalization(NormalizationMode.SOURCE), crossfadeMode = CrossfadeMode.SOURCE)
        val facts = sheet(stream(queue = queue)).facts("Music Assistant")
        assertEquals("Applied by Qobuz", facts["Normalization"])
        assertEquals("Applied by Qobuz", facts["Crossfade"])
    }

    @Test fun aDspThatDoesNothingIsLeftOutAndOneAGroupTurnsOffIsNot() {
        assertNull(sheet(stream(dsp = DspDetails(DspState.ENABLED))).facts("Music Assistant")["DSP"])
        assertEquals("Unavailable for this group", sheet(stream(dsp = DspDetails(DspState.DISABLED_BY_UNSUPPORTED_GROUP))).facts("Music Assistant")["DSP"])
    }

    @Test fun onThisDeviceTheOutputIsAddedAndADecoderOnlyWhenItDiffers() {
        val sheet = sheet(stream(), thisDevice(OutputFormat(48000, 16, fromDevice = true)))
        assertEquals(listOf("Input", "Music Assistant", "Delivery", "Output"), sheet.stages.map { it.heading })
        assertEquals(mapOf<String, Any>("Running at" to "48\u00A0kHz · 16-bit"), sheet.facts("Output"))
        assertEquals("Good", sheet.verdict)
        assertEquals(listOf("Output 44.1 \u2192 48\u00A0kHz", "Timing adjusted for sync"), sheet.changes.map { it.text })
        val deep = sheet(stream(FLAC_24_96, quality = AudioQuality.HI_RES), thisDevice(OutputFormat(96000, null, fromDevice = false)))
        assertEquals(mapOf<String, Any>("Format" to "FLAC · 44.1\u00A0kHz · 16-bit"), deep.facts("Decoder"))
        assertEquals(mapOf<String, Any>("Receives" to "44.1\u00A0kHz · 16-bit", "Running at" to "96\u00A0kHz"), deep.facts("Output"))
        assertEquals(listOf("Timing adjusted for sync"), deep.changes.map { it.text })
    }

    @Test fun theDeliverySaysWhatThisDeviceAskedFor() {
        fun asked(request: SpeakerRequest?) = sheet(stream(), thisDevice(null).copy(asked = request)).facts("Delivery")["Asked for"]
        assertEquals("FLAC · 24-bit", asked(SpeakerRequest(SpeakerCodec.FLAC, 24)))
        assertEquals("PCM · 48\u00A0kHz · 16-bit", asked(SpeakerRequest(SpeakerCodec.PCM, 16, keepsTrackRate = false)))
        assertEquals("OPUS", asked(SpeakerRequest(SpeakerCodec.OPUS, 16)))
        assertNull(asked(null))
        assertNull(sheet(stream()).facts("Delivery")["Asked for"])
    }

    @Test fun theOutputSaysItsDeviceAndWhatThatSupports() {
        fun output(device: OutputDevice?) = sheet(stream(), thisDevice(OutputFormat(48000, 16, fromDevice = true, device))).facts("Output")
        assertEquals(
            mapOf<String, Any>(
                "Device" to "AV Receiver",
                "Connection" to "HDMI",
                "Running at" to "48\u00A0kHz · 16-bit",
                "Supports" to "192\u00A0kHz · 24-bit",
            ),
            output(OutputDevice("AV Receiver", OutputRoute.HDMI, 192000, 24)),
        )
        assertEquals(setOf("Connection", "Running at"), output(OutputDevice("hdmi", OutputRoute.HDMI, null, null)).keys)
        assertEquals(setOf("Running at"), output(OutputDevice(null, null, null, null)).keys)
    }

    @Test fun bluetoothIsNamedOnceAmongTheChangesOrAsTheConnection() {
        val local = thisDevice(OutputFormat(44100, 16, fromDevice = true, OutputDevice("Headphones", OutputRoute.BLUETOOTH, null, null)))
        val judged = sheet(stream(), local)
        assertEquals("Fair", judged.verdict)
        assertEquals(listOf(PathChange(NotBitPerfectReason.Bluetooth::class, "Bluetooth", cost = 3.0), PathChange(NotBitPerfectReason.TimingAdjusted::class, "Timing adjusted for sync", cost = 0.0)), judged.changes)
        assertEquals(setOf("Device", "Running at"), judged.facts("Output").keys)
        assertEquals(lossless, judged.facts("Input")["Quality"])
        assertEquals(setOf("Format"), judged.facts("Delivery").keys)
        val unjudged = sheet(stream(delivered = AudioFormat("?", 44100, 16)), local)
        assertEquals("Bluetooth", unjudged.facts("Output")["Connection"])
    }

    @Test fun anotherSpeakerIsNamedWithHowItIsReached() {
        val speaker = Player("living", name = "Living Room", outputProtocols = listOf(OutputProtocol("a", "AirPlay")), activeOutputProtocol = "a")
        val sheet = sheet(stream(), speaker = speaker)
        assertEquals("AirPlay", sheet.facts("Delivery")["Via"])
        assertEquals(mapOf<String, Any>("Speaker" to "Living Room"), sheet.facts("Output"))
        assertNull(sheet(stream(), speaker = speaker.copy(activeOutputProtocol = null)).facts("Delivery")["Via"])
        assertEquals(setOf("Running at"), sheet(stream(), thisDevice(OutputFormat(44100, 16, fromDevice = true)), speaker).facts("Output").keys)
    }

    @Test fun onlyChannelsOtherThanStereoAreListedAndOnlyOnce() {
        val surround = FLAC_16_44.copy(channels = 6)
        assertNull(sheet(stream()).facts("Input")["Channels"])
        assertEquals("6", sheet(stream(surround)).facts("Input")["Channels"])
        assertEquals("Mono", sheet(stream(FLAC_16_44.copy(channels = 1))).facts("Input")["Channels"])
        assertNull(sheet(stream(surround, delivered = FLAC_16_44)).facts("Input")["Channels"])
    }

    @Test fun theAudioSettingsAreOfferedOnceAndOnlyOnThisDevice() {
        val local = thisDevice(OutputFormat(48000, 16, fromDevice = true))
        assertEquals(PathFixAction("Audio settings", PathFix.StreamFormat), sheet(stream(), local).settings)
        assertEquals("Audio settings", sheet(stream(chain = false), local).settings?.label)
        assertNull(sheet(stream()).settings)
        val path = audioPathOf(stream(), "living", "living", local, names)!!
        assertNull(pathSheetOf(path, EnglishStrings, path.reasons.associateWith { PathFix.MatchOutput }).settings)
    }

    @Test fun onThisDeviceAnUnseenOutputIsNeverCalledBitPerfect() {
        val sheet = sheet(stream(), thisDevice(output = null, volume = 80))
        assertEquals("Excellent", sheet.verdict)
        assertEquals(listOf("Volume 80%", "Output unknown", "Timing adjusted for sync"), sheet.changes.map { it.text })
        assertEquals(listOf("Input", "Music Assistant", "Delivery"), sheet.stages.map { it.heading })
    }

    @Test fun eachChangeSaysTheStarsItTakesOff() {
        val queue = untouched.copy(crossfadeMode = CrossfadeMode.STANDARD_CROSSFADE)
        val sheet = sheet(stream(FLAC_24_96, delivered = AudioFormat("flac", 48000, 24), bitPerfect = false, queue = queue))
        assertEquals(2.5, sheet.stars)
        assertEquals("Good", sheet.verdict)
        assertEquals(
            listOf(PathChange(NotBitPerfectReason.Resampled::class, "96 \u2192 48\u00A0kHz", cost = 2.0), PathChange(NotBitPerfectReason.Crossfade::class, "Crossfade", cost = 0.5)),
            sheet.changes,
        )
        assertEquals(5.0, sheet(stream()).stars)
        assertNull(sheet(stream(chain = false)).stars)
    }

    @Test fun lossyHasNoBadgeAndKeepsItsWord() {
        val poor = sheet(stream(AudioFormat("mp3", 44100, 16, bitRate = 128), delivered = FLAC_16_44, quality = AudioQuality.LOW, bitPerfect = false))
        assertEquals("Poor", poor.verdict)
        assertEquals(listOf("Lossy source · 128\u00A0kbps"), poor.changes.map { it.text })
        assertEquals(mapOf("Format" to "MP3 · 44.1\u00A0kHz", "From" to "Qobuz", "Quality" to lossy), poor.facts("Input"))
        val fair = sheet(stream(AudioFormat("ogg", 44100, 16, bitRate = 320), delivered = FLAC_16_44, quality = AudioQuality.STANDARD, bitPerfect = false))
        assertEquals("Fair", fair.verdict)
    }

    @Test fun everyReasonHasItsOwnWords() {
        val words = mapOf(
            NotBitPerfectReason.LossySource(320, PathVerdict.FAIR) to "Lossy source · 320\u00A0kbps",
            NotBitPerfectReason.LossySource(null, PathVerdict.POOR) to "Lossy source",
            NotBitPerfectReason.LossyDelivery(FormatParts("AAC", lossless = false, sampleRate = 44100, bitRate = 256), PathVerdict.FAIR) to
                "Lossy delivery · AAC 256\u00A0kbps",
            NotBitPerfectReason.LossyDelivery(null, PathVerdict.FAIR) to "Lossy delivery",
            NotBitPerfectReason.Resampled(96000, 48000) to "96 \u2192 48\u00A0kHz",
            NotBitPerfectReason.ReducedDepth(24, 16) to "24 \u2192 16-bit",
            NotBitPerfectReason.ChannelsChanged(6, 2) to "6 \u2192 2 channels",
            NotBitPerfectReason.ChannelsChanged(2, 1) to "Mono",
            NotBitPerfectReason.ChannelRouting("FL") to "Source channel: Left",
            NotBitPerfectReason.ChannelRouting("FR") to "Source channel: Right",
            NotBitPerfectReason.ChannelRouting("ALL") to "Mixed to mono",
            NotBitPerfectReason.ChannelRouting("LFE") to "Source channel: LFE",
            NotBitPerfectReason.Dsp to "DSP",
            NotBitPerfectReason.PlaybackSpeed(1.25) to "Speed 1.25×",
            NotBitPerfectReason.Overlay to "Ambient sound",
            NotBitPerfectReason.OutputResampled(44100, 48000) to "Output 44.1 \u2192 48\u00A0kHz",
            NotBitPerfectReason.OutputReducedDepth(24, 16) to "Output 24 \u2192 16-bit",
            NotBitPerfectReason.Bluetooth to "Bluetooth",
            NotBitPerfectReason.TimingAdjusted to "Timing adjusted for sync",
            NotBitPerfectReason.Normalisation to "Normalization",
            NotBitPerfectReason.Crossfade to "Crossfade",
            NotBitPerfectReason.VoiceOver to "Voice-over",
            NotBitPerfectReason.InAppVolume(80) to "Volume 80%",
            NotBitPerfectReason.Muted to "Muted",
            NotBitPerfectReason.ServerUnconfirmed to "Not confirmed bit-perfect",
            NotBitPerfectReason.OutputNotDetected to "Output unknown",
        )
        words.forEach { (reason, text) -> assertEquals(text, reasonText(reason, EnglishStrings)) }
    }

    @Test fun aCleanStreamIsBitPerfectOnAnotherSpeakerAndExcellentOnThisDevice() {
        val another = sheet(stream())
        assertEquals("Bit-perfect" to 5.0, another.verdict to another.stars)
        val here = sheet(stream(), thisDevice(OutputFormat(44100, 16, fromDevice = true)))
        assertEquals("Excellent" to 4.0, here.verdict to here.stars)
        assertEquals(listOf(PathChange(NotBitPerfectReason.TimingAdjusted::class, "Timing adjusted for sync", cost = 1.0)), here.changes)
    }

    @Test fun theVerdictsAreFiveWords() {
        assertEquals(listOf("Bit-perfect", "Excellent", "Good", "Fair", "Poor"), PathVerdict.entries.map { EnglishStrings.get(verdictText(it)) })
    }

    @Test fun theSubtitleSaysWhoHandlesOrLimitsTheAudio() {
        val normalised = untouched.copy(normalization = Normalization(NormalizationMode.MEASUREMENT_ONLY, appliedGainDb = -6.2))
        val mp3 = AudioFormat("mp3", 44100, 16, bitRate = 320)
        val output = OutputFormat(44100, 16, fromDevice = true)
        assertEquals("handled by the DAC", sheet(stream()).subtitle)
        assertEquals("handled by this device", sheet(stream(), thisDevice(output)).subtitle)
        assertEquals("handled by Music Assistant", sheet(stream(bitPerfect = false, queue = normalised)).subtitle)
        assertEquals("handled by this device", sheet(stream(), thisDevice(output, volume = 80)).subtitle)
        assertEquals("handled by Music Assistant and this device", sheet(stream(bitPerfect = false, queue = normalised), thisDevice(output, volume = 80)).subtitle)
        assertEquals("limited by the source", sheet(stream(mp3, FLAC_16_44, AudioQuality.STANDARD, bitPerfect = false)).subtitle)
        assertEquals("limited by the delivery", sheet(stream(FLAC_16_44, mp3, AudioQuality.STANDARD, AudioQuality.LOSSLESS, bitPerfect = false)).subtitle)
        assertNull(sheet(stream(chain = false)).subtitle)
    }

    @Test fun aChangeSaysWhatItsFixDoesAndToWhichSpeaker() {
        val fixes = ServerSetting.entries.map { PathFix.Server(it, "living", "Living Room", allowed = true) } + PathFix.MatchOutput
        val normalised = untouched.copy(normalization = Normalization(NormalizationMode.MEASUREMENT_ONLY, appliedGainDb = -6.2))
        val path = audioPathOf(stream(bitPerfect = false, queue = normalised), "living", "living", null, names)!!
        assertEquals(
            listOf(
                "Turn off normalization for Living Room", "Turn off DSP for Living Room", "Turn off crossfade for Living Room",
                "Set speed to 1× for Living Room", "Turn off ambient sound for Living Room", "Open This device settings",
            ),
            fixes.map { fix -> pathSheetOf(path, EnglishStrings, mapOf(NotBitPerfectReason.Normalisation to fix)).changes.single().fix!!.label },
        )
        assertNull(pathSheetOf(path, EnglishStrings).changes.single().fix)
    }
}
