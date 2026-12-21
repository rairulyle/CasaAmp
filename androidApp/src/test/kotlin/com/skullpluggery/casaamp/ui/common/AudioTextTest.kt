package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.audio.DeductionReason
import com.skullpluggery.casaamp.core.audio.FormatParts
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.AudioQuality
import com.skullpluggery.casaamp.core.model.CrossfadeMode
import com.skullpluggery.casaamp.core.model.DspFilterType
import com.skullpluggery.casaamp.core.model.DspState
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.NormalizationMode
import com.skullpluggery.casaamp.core.model.ProviderMapping
import com.skullpluggery.casaamp.core.providers.ProviderNames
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
        assertEquals("FLAC · 24-bit · 96\u00A0kHz", formatText(FormatParts("FLAC", lossless = true, bitDepth = 24, sampleRate = 96000), s))
        assertEquals("FLAC · 16-bit · 44.1\u00A0kHz", formatText(FormatParts("FLAC", lossless = true, bitDepth = 16, sampleRate = 44100), s))
        assertEquals("FLAC · 88.2\u00A0kHz", formatText(FormatParts("FLAC", lossless = true, sampleRate = 88200), s))
        assertEquals("AAC · 256\u00A0kbps", formatText(FormatParts("AAC", lossless = false, bitRate = 256), s))
        assertEquals("PCM · 32-bit float · 48\u00A0kHz", formatText(FormatParts("PCM", lossless = true, bitDepth = 32, sampleRate = 48000, isFloat = true), s))
        assertEquals("MP3", formatText(FormatParts("MP3", lossless = false), s))
    }

    @Test fun theLineEndsWithTheSourceOnlyWhenItsNameIsKnown() {
        val format = FormatParts("FLAC", lossless = true, bitDepth = 16, sampleRate = 44100)
        assertEquals("FLAC · 16-bit · 44.1\u00A0kHz · Qobuz", qualityLineText(QualityLine(QualityTier.LOSSLESS, format, "Qobuz"), s))
        assertEquals("FLAC · 16-bit · 44.1\u00A0kHz", qualityLineText(QualityLine(QualityTier.LOSSLESS, format, null), s))
        assertEquals("16-bit · 44.1\u00A0kHz · Qobuz", qualityLineText(QualityLine(QualityTier.LOSSLESS, format, "Qobuz"), s, short = true))
        assertEquals("320\u00A0kbps · Spotify", qualityLineText(QualityLine(null, FormatParts("OGG", lossless = false, bitRate = 320), "Spotify"), s, short = true))
        assertEquals("Spotify", qualityLineText(QualityLine(null, FormatParts("OGG", lossless = false), "Spotify"), s, short = true))
    }

    @Test fun numbersReadAsPeopleWriteThem() {
        assertEquals("48", kiloHertz(48000))
        assertEquals("44.1", kiloHertz(44100))
        assertEquals("352.8", kiloHertz(352800))
        assertEquals("\u22126.2", signedDecibels(-6.2))
        assertEquals("+2.0", signedDecibels(2.0))
        assertEquals("0.0", signedDecibels(0.0))
        assertEquals("\u221215", points(15))
    }

    @Test fun badgesAndRatingsHaveTheirWords() {
        assertEquals("HI-RES", s.get(tierLabel(QualityTier.HI_RES)))
        assertEquals("LOSSLESS", s.get(tierLabel(QualityTier.LOSSLESS)))
        assertEquals(
            listOf("Not enough information", "Low quality", "High quality", "Lossless", "Hi-res lossless"),
            AudioQuality.entries.map { s.get(ratingWords(it)) },
        )
    }

    @Test fun everyTypedValueHasItsOwnWords() {
        val reasons = DeductionReason.entries.map { s.get(deductionText(it)) }
        assertEquals(reasons.size, reasons.toSet().size)
        assertEquals("This device's output resamples", s.get(deductionText(DeductionReason.OUTPUT_RESAMPLED)))
        val filters = DspFilterType.entries.map { s.get(filterText(it)) }
        assertEquals(filters.size, filters.toSet().size)
        assertEquals("Live loudness levelling", s.get(normalisationText(NormalizationMode.DYNAMIC)!!))
        assertNull(normalisationText(NormalizationMode.UNKNOWN))
        assertEquals("Smart crossfade", s.get(crossfadeText(CrossfadeMode.SMART_CROSSFADE)!!))
        assertNull(crossfadeText(CrossfadeMode.UNKNOWN))
        assertEquals("Off in this group", s.get(dspStateText(DspState.DISABLED_BY_UNSUPPORTED_GROUP)!!))
        assertNull(dspStateText(DspState.UNKNOWN))
        (NormalizationMode.entries.mapNotNull(::normalisationText) + CrossfadeMode.entries.mapNotNull(::crossfadeText))
            .forEach { assertTrue(s.get(it).isNotBlank()) }
    }

    @Test fun onlyTheFocusedRowShowsItsListedQuality() {
        val track = item(MediaType.TRACK, AudioFormat("flac", 96000, 24))
        assertNull(rowQualityOf(track, focused = false, providers))
        assertEquals(QualityLine(QualityTier.HI_RES, FormatParts("FLAC", lossless = true, bitDepth = 24, sampleRate = 96000), "Qobuz"), rowQualityOf(track, focused = true, providers))
        val spotify = item(MediaType.TRACK, AudioFormat("ogg", 44100, 16, bitRate = 320), instance = "spotify--s")
        assertEquals(QualityLine(null, FormatParts("OGG", lossless = false, bitRate = 320), "Spotify"), rowQualityOf(spotify, focused = true, providers))
        assertNull(rowQualityOf(item(MediaType.TRACK, null), focused = true, providers))
    }

    @Test fun theHeroShowsQualityForAlbumsAndTracksOnly() {
        val flac = AudioFormat("flac", 44100, 16)
        assertEquals(QualityTier.LOSSLESS, heroQualityOf(item(MediaType.ALBUM, flac), providers)?.tier)
        assertEquals(QualityTier.LOSSLESS, heroQualityOf(item(MediaType.TRACK, flac), providers)?.tier)
        listOf(MediaType.ARTIST, MediaType.PLAYLIST, MediaType.RADIO).forEach { assertNull(heroQualityOf(item(it, flac), providers)) }
    }
}
