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

private fun thisDevice(output: OutputFormat?, volume: Int = 100, timingAdjusted: Boolean = true) =
    LocalStage(StreamQualityInfo("FLAC", 44100, 16), output, volume, muted = false, timingAdjusted = timingAdjusted)

private fun sheet(stream: StreamDetails, local: LocalStage? = null, speaker: Player? = null) =
    pathSheetOf(audioPathOf(stream, "living", "living", local, names, speaker)!!, EnglishStrings)

private fun PathSheet.card(title: String) = cards.single { it.title == title }

private fun List<Fact>.said() = associate { it.label to listOfNotNull(it.value, it.note).joinToString(" | ") }

private fun PathSheet.facts(title: String) = card(title).facts.said()

/* What the summary says beside the format that is heard. */
private fun PathSheet.outputFacts() = summary.facts.said() - setOf("Format", "Sample rate", "Bit depth", "Bit rate")

private val lossless = QualityClass.Badge(QualityTier.LOSSLESS)
private val hiRes = QualityClass.Badge(QualityTier.HI_RES)
private val lossy = QualityClass.Word("Lossy")

class AudioPathRowsTest {
    @Test fun anUntouchedLosslessStreamToAnotherSpeaker() {
        val sheet = sheet(stream())
        assertEquals("Bit-perfect", sheet.summary.headline)
        assertEquals("Every sample arrives as the source has it.", sheet.summary.why)
        assertEquals("Bit-perfect" to 5.0, sheet.summary.rating to sheet.summary.stars)
        assertEquals(lossless, sheet.summary.quality)
        assertEquals(mapOf("Format" to "FLAC", "Sample rate" to "44.1\u00A0kHz", "Bit depth" to "16-bit"), sheet.summary.facts.said())
        assertEquals(emptyList(), sheet.changes.map { it.text })
        assertEquals(listOf("Source", "Music Assistant", "Delivery"), sheet.cards.map { it.title })
        assertEquals(mapOf("From" to "Qobuz", "Format" to "FLAC", "Sample rate" to "44.1\u00A0kHz", "Bit depth" to "16-bit", "Channels" to "Stereo"), sheet.facts("Source"))
        assertEquals(mapOf("Format" to "PCM", "Sample rate" to "44.1\u00A0kHz", "Bit depth" to "16-bit"), sheet.facts("Music Assistant"))
        assertEquals(mapOf("Format" to "FLAC", "Sample rate" to "44.1\u00A0kHz", "Bit depth" to "16-bit"), sheet.facts("Delivery"))
        assertEquals(listOf(lossless, null, lossless), sheet.cards.map { it.quality })
    }

    @Test fun withoutAChainOnlyTheSourceIsKnown() {
        val sheet = sheet(stream(chain = false))
        assertEquals("Lossless source", sheet.summary.headline)
        assertEquals("Music Assistant doesn't say what happens to it on the way.", sheet.summary.why)
        assertNull(sheet.summary.rating)
        assertNull(sheet.summary.stars)
        assertEquals(emptyList(), sheet.changes.map { it.text })
        assertEquals(listOf("Source"), sheet.cards.map { it.title })
        val unknown = sheet(stream(AudioFormat("dtshd", 48000, 24), chain = false, quality = AudioQuality.UNKNOWN))
        assertEquals("Not enough information" to "Music Assistant doesn't say what this stream is.", unknown.summary.headline to unknown.summary.why)
        assertEquals(emptyList(), unknown.summary.facts)
        assertNull(unknown.summary.quality)
    }

    @Test fun theCardsSayWhatEachStepDoes() {
        val queue = untouched.copy(
            pcmFormat = AudioFormat("f32le", 96000, 32),
            normalization = Normalization(NormalizationMode.MEASUREMENT_ONLY, MeasurementSource.TRACK, targetLufs = -17.0, measuredLufs = -10.8, appliedGainDb = -6.2),
            crossfadeMode = CrossfadeMode.STANDARD_CROSSFADE,
            playbackSpeed = 1.25,
            overlayActive = true,
        )
        val dsp = DspDetails(DspState.ENABLED, outputGain = -2.0, filters = listOf(DspFilter(DspFilterType.PARAMETRIC_EQ)))
        val sheet = sheet(stream(FLAC_24_96, delivered = AudioFormat("flac", 48000, 24), quality = AudioQuality.HI_RES, bitPerfect = false, queue = queue, dsp = dsp, channel = "FL"))
        assertEquals("Fair", sheet.summary.rating)
        assertEquals("Lossless, converted", sheet.summary.headline)
        assertEquals("Music Assistant changes the sample rate from 96\u00A0kHz to 48\u00A0kHz.", sheet.summary.why)
        assertEquals("48\u00A0kHz | From 96\u00A0kHz", sheet.summary.facts.said()["Sample rate"])
        assertEquals(
            listOf("96 \u2192 48\u00A0kHz", "Source channel: Left", "DSP", "Speed 1.25×", "Ambient sound", "Normalization", "Crossfade"),
            sheet.changes.map { it.text },
        )
        assertEquals(
            mapOf(
                "Format" to "32-bit float PCM",
                "Sample rate" to "96\u00A0kHz",
                "Normalization" to "Measured | By track",
                "Gain" to "\u22126.2 dB",
                "Target" to "\u221217 LUFS",
                "Crossfade" to "Standard",
                "DSP" to "Parametric EQ, Output Gain (\u22122 dB)",
                "Speed" to "1.25×",
                "Ambient sound" to "On",
            ),
            sheet.facts("Music Assistant"),
        )
        assertEquals("\u221210.8 LUFS", sheet.facts("Source")["Loudness"])
        assertEquals(mapOf("Format" to "FLAC", "Sample rate" to "48\u00A0kHz | From 96\u00A0kHz", "Bit depth" to "24-bit"), sheet.facts("Delivery"))
        assertEquals(hiRes, sheet.card("Delivery").quality)
    }

    @Test fun theSourceSaysWhatTheServerKnowsOfIt() {
        val facts = sheet(stream().copy(loudness = -10.84, albumLoudness = -9.0, size = 29_940_000.0, duration = 193.7)).facts("Source")
        assertEquals(listOf("\u221210.84 LUFS", "\u22129 LUFS", "29.9 MB", "3:13"), listOf("Loudness", "Album loudness", "Size", "Length").map(facts::get))
        assertEquals(emptySet(), sheet(stream()).facts("Source").keys intersect setOf("Loudness", "Album loudness", "Size", "Length", "Bit rate"))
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
        assertEquals(listOf("Source", "Music Assistant", "Delivery"), sheet.cards.map { it.title })
        assertEquals(mapOf("Running at" to "48\u00A0kHz · 16-bit", "Volume" to "100%"), sheet.outputFacts())
        assertEquals("Good", sheet.summary.rating)
        assertEquals("This device's output changes the sample rate from 44.1\u00A0kHz to 48\u00A0kHz.", sheet.summary.why)
        assertEquals(listOf("Output 44.1 \u2192 48\u00A0kHz", "Timing adjusted for sync"), sheet.changes.map { it.text })
        val deep = sheet(stream(FLAC_24_96, quality = AudioQuality.HI_RES), thisDevice(OutputFormat(96000, null, fromDevice = false)))
        assertEquals(mapOf("Format" to "FLAC", "Sample rate" to "44.1\u00A0kHz", "Bit depth" to "16-bit"), deep.facts("Decoder"))
        assertEquals(mapOf("Receives" to "44.1\u00A0kHz · 16-bit", "Running at" to "96\u00A0kHz", "Volume" to "100%"), deep.outputFacts())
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
        fun output(device: OutputDevice?) = sheet(stream(), thisDevice(OutputFormat(48000, 16, fromDevice = true, device))).outputFacts() - "Volume"
        assertEquals(
            mapOf(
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

    @Test fun theOutputSaysItsVolumeAndWhetherItIsMuted() {
        fun volume(level: Int, muted: Boolean) = sheet(stream(), thisDevice(null, level).copy(muted = muted)).outputFacts()
        assertEquals(mapOf("Volume" to "80%"), volume(80, muted = false))
        assertEquals(mapOf("Volume" to "80% | Muted"), volume(80, muted = true))
    }

    @Test fun bluetoothTakesTheBadgeAndSaysNothingOfAFormat() {
        val local = thisDevice(OutputFormat(44100, 16, fromDevice = true, OutputDevice("Headphones", OutputRoute.BLUETOOTH, null, null)))
        val judged = sheet(stream(), local)
        assertEquals(listOf("Lossy over Bluetooth", "Bluetooth leaves out part of the sound.", "Fair"), judged.summary.run { listOf(headline, why, rating) })
        assertNull(judged.summary.quality)
        assertEquals(mapOf("Device" to "Headphones", "Connection" to "Bluetooth", "Running at" to "44.1\u00A0kHz · 16-bit", "Volume" to "100%"), judged.summary.facts.said())
        assertEquals(listOf(PathChange(NotBitPerfectReason.Bluetooth::class, "Bluetooth", cost = 3.0), PathChange(NotBitPerfectReason.TimingAdjusted::class, "Timing adjusted for sync", cost = 0.0)), judged.changes)
        assertEquals(lossless, judged.card("Source").quality)
        assertNull(judged.card("Delivery").quality)
    }

    @Test fun anotherSpeakerIsNamedWithHowItIsReached() {
        val speaker = Player("living", name = "Living Room", outputProtocols = listOf(OutputProtocol("a", "AirPlay")), activeOutputProtocol = "a")
        val sheet = sheet(stream(), speaker = speaker)
        assertEquals("AirPlay", sheet.facts("Delivery")["Via"])
        assertEquals(listOf("Format", "Sample rate", "Bit depth", "Speaker"), sheet.summary.facts.map { it.label })
        assertEquals(mapOf("Speaker" to "Living Room"), sheet.outputFacts())
        assertEquals(listOf("Source", "Music Assistant", "Delivery"), sheet.cards.map { it.title })
        assertNull(sheet(stream(), speaker = speaker.copy(activeOutputProtocol = null)).facts("Delivery")["Via"])
        assertNull(sheet(stream(), thisDevice(OutputFormat(44100, 16, fromDevice = true)), speaker).outputFacts()["Speaker"])
    }

    @Test fun theChannelsAreNamedOrCounted() {
        assertEquals("6", sheet(stream(FLAC_16_44.copy(channels = 6))).facts("Source")["Channels"])
        assertEquals("Mono", sheet(stream(FLAC_16_44.copy(channels = 1))).facts("Source")["Channels"])
        assertNull(sheet(stream(FLAC_16_44.copy(channels = 0))).facts("Source")["Channels"])
    }

    @Test fun theAudioSettingsAreOfferedOnceAndOnlyOnThisDevice() {
        val local = thisDevice(OutputFormat(48000, 16, fromDevice = true))
        assertEquals(PathFixAction("Audio settings", PathFix.StreamFormat), sheet(stream(), local).settings)
        assertEquals("Audio settings", sheet(stream(chain = false), local).settings?.label)
        assertNull(sheet(stream()).settings)
        val path = audioPathOf(stream(), "living", "living", local, names)!!
        listOf(PathFix.MatchOutput, PathFix.HighSampleRates).forEach { fix -> assertNull(pathSheetOf(path, EnglishStrings, path.reasons.associateWith { fix }).settings) }
    }

    @Test fun onThisDeviceUntouchedSamplesReadAsOnAnyOtherSpeaker() {
        val summary = sheet(stream(), thisDevice(OutputFormat(44100, 16, fromDevice = true), timingAdjusted = false)).summary
        val elsewhere = sheet(stream()).summary
        assertEquals(listOf("Bit-perfect", "Bit-perfect", 5.0), listOf(summary.headline, summary.rating, summary.stars))
        assertEquals(listOf(elsewhere.headline, elsewhere.rating, elsewhere.stars, elsewhere.why), listOf(summary.headline, summary.rating, summary.stars, summary.why))
    }

    @Test fun onThisDeviceAnUnseenOutputIsNeverCalledBitPerfect() {
        val sheet = sheet(stream(), thisDevice(output = null, volume = 80))
        assertEquals("Excellent", sheet.summary.rating)
        assertEquals("Lossless, adjusted" to "This device turns the volume down to 80%.", sheet.summary.headline to sheet.summary.why)
        assertEquals(listOf("Volume 80%", "Output unknown", "Timing adjusted for sync"), sheet.changes.map { it.text })
        assertEquals("This device doesn't say what its output does.", sheet(stream(), thisDevice(output = null)).summary.why)
    }

    @Test fun eachChangeSaysTheStarsItTakesOff() {
        val queue = untouched.copy(crossfadeMode = CrossfadeMode.STANDARD_CROSSFADE)
        val sheet = sheet(stream(FLAC_24_96, delivered = AudioFormat("flac", 48000, 24), bitPerfect = false, queue = queue))
        assertEquals("Good" to 2.5, sheet.summary.rating to sheet.summary.stars)
        assertEquals(
            listOf(PathChange(NotBitPerfectReason.Resampled::class, "96 \u2192 48\u00A0kHz", cost = 2.0), PathChange(NotBitPerfectReason.Crossfade::class, "Crossfade", cost = 0.5)),
            sheet.changes,
        )
    }

    @Test fun aLossySourceHasNoBadgeAndKeepsItsWord() {
        val poor = sheet(stream(AudioFormat("mp3", 44100, 16, bitRate = 128), delivered = FLAC_16_44, quality = AudioQuality.LOW, bitPerfect = false))
        assertEquals(listOf("Lossy source", "The source is MP3 from Qobuz, which leaves out part of the sound.", "Poor"), poor.summary.run { listOf(headline, why, rating) })
        assertNull(poor.summary.quality)
        assertEquals(mapOf("Format" to "MP3", "Bit rate" to "128\u00A0kbps"), poor.summary.facts.said())
        assertEquals(listOf("Lossy source · 128\u00A0kbps"), poor.changes.map { it.text })
        assertEquals(mapOf("From" to "Qobuz", "Format" to "MP3", "Sample rate" to "44.1\u00A0kHz", "Bit rate" to "128\u00A0kbps", "Channels" to "Stereo"), poor.facts("Source"))
        assertEquals(lossy, poor.card("Source").quality)
        val nameless = stream(AudioFormat("ogg", 44100, 16, bitRate = 320), delivered = FLAC_16_44, quality = AudioQuality.STANDARD, bitPerfect = false).copy(provider = "gone")
        assertEquals("The source is OGG, which leaves out part of the sound.", sheet(nameless).summary.why)
    }

    @Test fun aLossyStreamSaysWhoWantedIt() {
        val opus = stream(delivered = AudioFormat("opus", 48000, 16), quality = AudioQuality.UNKNOWN, inputQuality = AudioQuality.LOSSLESS, bitPerfect = false)
        val sent = sheet(opus).summary
        assertEquals("Lossy stream" to "Music Assistant sends it as OPUS, which leaves out part of the sound.", sent.headline to sent.why)
        assertNull(sent.quality)
        val fromHiRes = sheet(stream(FLAC_24_96, delivered = AudioFormat("opus", 48000, 16, bitRate = 256), quality = AudioQuality.UNKNOWN, inputQuality = AudioQuality.HI_RES, bitPerfect = false))
        assertEquals(listOf(null, hiRes, lossy), listOf(fromHiRes.summary.quality, fromHiRes.card("Source").quality, fromHiRes.card("Delivery").quality))
        val device = LocalStage(null, OutputFormat(48000, 16, fromDevice = true), 100, muted = false, SpeakerRequest(SpeakerCodec.OPUS, 16))
        assertEquals("This device asks for OPUS, which leaves out part of the sound.", sheet(opus, device).summary.why)
        val undescribed = sheet(stream(chain = false), device).summary
        assertEquals("Lossy stream" to "This device asks for OPUS, which leaves out part of the sound.", undescribed.headline to undescribed.why)
    }

    @Test fun everyReasonThatCanDecideHasASentenceOfItsOwn() {
        val paths = listOf(
            stream(bitPerfect = null),
            stream(queue = untouched.copy(normalization = Normalization(NormalizationMode.DYNAMIC))),
            stream(queue = untouched.copy(crossfadeMode = CrossfadeMode.SMART_CROSSFADE)),
            stream(queue = untouched.copy(crossfadeMode = CrossfadeMode.VOICE_OVER)),
            stream(queue = untouched.copy(playbackSpeed = 1.5)),
            stream(queue = untouched.copy(overlayActive = true)),
            stream(dsp = DspDetails(DspState.ENABLED, outputGain = -2.0)),
            stream(FLAC_24_96, delivered = AudioFormat("flac", 96000, 16)),
            stream(FLAC_16_44.copy(channels = 6), delivered = FLAC_16_44),
            stream(channel = "FL"), stream(channel = "FR"), stream(channel = "ALL"), stream(channel = "LFE"),
        ).map { sheet(it) } + listOf(
            sheet(stream(), thisDevice(OutputFormat(44100, 16, fromDevice = true))),
            sheet(stream(), thisDevice(OutputFormat(44100, 16, fromDevice = true)).copy(muted = true)),
            sheet(stream(AudioFormat("flac", 44100, 24)), thisDevice(OutputFormat(44100, 16, fromDevice = true))),
        )
        assertEquals(
            listOf(
                "Music Assistant doesn't say whether every sample stays as it is.",
                "Music Assistant changes the loudness.",
                "Music Assistant blends each track into the next.",
                "Music Assistant adds a voice-over.",
                "Music Assistant plays it at 1.5× speed.",
                "Music Assistant adds ambient sound.",
                "Music Assistant changes the sound with DSP.",
                "Music Assistant reduces the bit depth from 24-bit to 16-bit.",
                "Music Assistant changes the number of channels from 6 to 2.",
                "Music Assistant plays only the left channel.",
                "Music Assistant plays only the right channel.",
                "Music Assistant mixes both channels into one.",
                "Music Assistant plays only one channel.",
                "This device adjusts only the timing, to stay in sync with Music Assistant.",
                "This device is muted.",
                "This device's output reduces the bit depth from 24-bit to 16-bit.",
            ),
            paths.map { it.summary.why },
        )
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

    @Test fun theVerdictsAreFiveWords() {
        assertEquals(listOf("Bit-perfect", "Excellent", "Good", "Fair", "Poor"), PathVerdict.entries.map { EnglishStrings.get(verdictText(it)) })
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
