package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.audio.FormatParts
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.CrossfadeMode
import com.skullpluggery.casaamp.core.model.DspFilterType
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.NormalizationMode
import com.skullpluggery.casaamp.core.model.ProviderMapping
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.providers.ProviderSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val s = EnglishStrings
private val providers = ProviderNames(mapOf("qobuz--a" to "Qobuz", "spotify--s" to "Spotify"), emptyMap())

private fun item(type: MediaType, format: AudioFormat?, instance: String = "qobuz--a") = MediaItem(
    itemId = "1",
    mediaType = type,
    providerMappings = listOf(ProviderMapping("p1", instance.substringBefore("--"), instance, true, null, format)),
)

class AudioTextTest {
    @Test fun formatsLosslessLossyAndFloat() {
        assertEquals("FLAC · 96\u00A0kHz · 24-bit", formatText(FormatParts("FLAC", lossless = true, bitDepth = 24, sampleRate = 96000), s))
        assertEquals("FLAC · 44.1\u00A0kHz · 16-bit", formatText(FormatParts("FLAC", lossless = true, bitDepth = 16, sampleRate = 44100), s))
        assertEquals("FLAC · 88.2\u00A0kHz", formatText(FormatParts("FLAC", lossless = true, sampleRate = 88200), s))
        assertEquals("AAC · 256\u00A0kbps", formatText(FormatParts("AAC", lossless = false, bitRate = 256), s))
        assertEquals("32-bit float PCM · 48\u00A0kHz", formatText(FormatParts("PCM", lossless = true, bitDepth = 32, sampleRate = 48000, isFloat = true), s))
        assertEquals("DTS · 1,536\u00A0kbps", formatText(FormatParts("DTS", lossless = false, bitRate = 1536), s))
        assertEquals("MP3", formatText(FormatParts("MP3", lossless = false), s))
    }

    @Test fun theTextIsTheFormatAloneAsTheSourceIsAnIcon() {
        val format = FormatParts("FLAC", lossless = true, bitDepth = 16, sampleRate = 44100)
        val qobuz = ProviderSource("Qobuz", null)
        assertEquals("FLAC · 44.1\u00A0kHz · 16-bit", qualityFormText(QualityLine(QualityTier.LOSSLESS, format, qobuz), FormatLevel.FULL, s))
        assertEquals("44.1\u00A0kHz · 16-bit", qualityFormText(QualityLine(QualityTier.LOSSLESS, format, qobuz), FormatLevel.SHORT, s))
        assertEquals("320\u00A0kbps", qualityFormText(QualityLine(null, FormatParts("OGG", lossless = false, bitRate = 320), qobuz), FormatLevel.SHORT, s))
        assertEquals("", qualityFormText(QualityLine(null, FormatParts("OGG", lossless = false), qobuz), FormatLevel.SHORT, s))
    }

    @Test fun numbersReadAsPeopleWriteThem() {
        assertEquals("48", kiloHertz(48000))
        assertEquals("44.1", kiloHertz(44100))
        assertEquals("352.8", kiloHertz(352800))
        assertEquals("\u22126.2", signedDecibels(-6.2))
        assertEquals("+2", signedDecibels(2.0))
        assertEquals("0", signedDecibels(0.0))
    }

    @Test fun badgesHaveTheirWords() {
        assertEquals("HI-RES", s.get(tierLabel(QualityTier.HI_RES)))
        assertEquals("LOSSLESS", s.get(tierLabel(QualityTier.LOSSLESS)))
    }

    @Test fun everyTypedValueHasItsOwnWords() {
        val filters = DspFilterType.entries.map { s.get(filterText(it)) }
        assertEquals(filters.size, filters.toSet().size)
        assertEquals("Live", s.get(normalisationText(NormalizationMode.DYNAMIC)!!))
        assertNull(normalisationText(NormalizationMode.DISABLED))
        assertNull(normalisationText(NormalizationMode.UNKNOWN))
        assertEquals("Smart", s.get(crossfadeText(CrossfadeMode.SMART_CROSSFADE)!!))
        assertNull(crossfadeText(CrossfadeMode.DISABLED))
        assertNull(crossfadeText(CrossfadeMode.VOICE_OVER))
        assertNull(crossfadeText(CrossfadeMode.UNKNOWN))
        (NormalizationMode.entries.mapNotNull(::normalisationText) + CrossfadeMode.entries.mapNotNull(::crossfadeText))
            .forEach { assertTrue(s.get(it).isNotBlank()) }
    }

    @Test fun theHeroShowsQualityForAlbumsAndTracksOnly() {
        val flac = AudioFormat("flac", 44100, 16)
        assertEquals(QualityTier.LOSSLESS, heroQualityOf(item(MediaType.ALBUM, flac), providers)?.tier)
        assertEquals(QualityTier.LOSSLESS, heroQualityOf(item(MediaType.TRACK, flac), providers)?.tier)
        listOf(MediaType.ARTIST, MediaType.PLAYLIST, MediaType.RADIO).forEach { assertNull(heroQualityOf(item(it, flac), providers)) }
    }
}
