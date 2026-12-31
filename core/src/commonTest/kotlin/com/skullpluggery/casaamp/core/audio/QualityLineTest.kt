package com.skullpluggery.casaamp.core.audio

import com.skullpluggery.casaamp.core.model.AudioFidelity
import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.AudioQuality
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.OutputDetails
import com.skullpluggery.casaamp.core.model.ProviderMapping
import com.skullpluggery.casaamp.core.model.StreamQualityInfo
import com.skullpluggery.casaamp.core.providers.ProviderIconRef
import com.skullpluggery.casaamp.core.providers.ProviderIconVariant
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.providers.ProviderSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private val PROVIDERS = ProviderNames(
    mapOf("qobuz--a1" to "Qobuz", "spotify--s" to "Spotify", "filesystem_local--x" to "My Music", "plex--p" to "Plex"),
    mapOf("qobuz" to "Qobuz", "spotify" to "Spotify", "tidal" to "Tidal"),
    nonStreaming = setOf("plex--p", "filesystem_local--x"),
    domains = mapOf("qobuz--a1" to "qobuz", "spotify--s" to "spotify", "filesystem_local--x" to "filesystem_local", "plex--p" to "plex"),
    iconVariants = mapOf("qobuz" to setOf(ProviderIconVariant.MONOCHROME, ProviderIconVariant.DEFAULT), "spotify" to setOf(ProviderIconVariant.DEFAULT)),
)
private val OGG_320 = AudioFormat("ogg", 44100, 16, bitRate = 320)

private fun mapping(
    format: AudioFormat?,
    instance: String = "qobuz--a1",
    domain: String = instance.substringBefore("--"),
    available: Boolean = true,
    inLibrary: Boolean? = null,
) = ProviderMapping("id-$instance", domain, instance, available, inLibrary, format)

private fun track(vararg mappings: ProviderMapping) =
    MediaItem(itemId = "1", mediaType = MediaType.TRACK, providerMappings = mappings.toList())

private fun listed(format: AudioFormat) = listedQualityOf(track(mapping(format)), PROVIDERS)

private fun thisDevice(output: OutputFormat?) = LocalStage(null, output, 100, false)

class QualityLineTest {
    @Test fun nowPlayingReadsTheStreamNeverTheLibraryLabel() {
        val spotify = track(mapping(OGG_320, instance = "spotify--s"))
        val asListed = listedQualityOf(spotify, PROVIDERS)!!
        assertNull(asListed.tier)
        assertEquals(FormatParts("OGG", lossless = false, bitRate = 320), asListed.format)

        val playing = stream(FLAC_16_44).copy(provider = "spotify--s")
        val line = qualityLineOf(playing, "living", "living", null, PROVIDERS)!!
        assertEquals(QualityTier.LOSSLESS, line.tier)
        assertEquals(FormatParts("FLAC", lossless = true, bitDepth = 16, sampleRate = 44100), line.format)
        assertEquals("Spotify", line.source?.name)
    }

    @Test fun theTierIsTheServersRatingOfThisSpeakersPath() {
        val mp3Delivery = stream(FLAC_24_96, delivered = AudioFormat("mp3", 44100, 16, bitRate = 320), inputQuality = AudioQuality.HI_RES, outputQuality = AudioQuality.STANDARD)
        val line = qualityLineOf(mp3Delivery, "living", "living", null, PROVIDERS)!!
        assertNull(line.tier)
        assertEquals("MP3", line.format.codec)
        assertEquals(QualityTier.HI_RES, qualityLineOf(stream(FLAC_24_96, inputQuality = AudioQuality.HI_RES), "living", "living", null, PROVIDERS)!!.tier)
        assertEquals(QualityTier.LOSSLESS, qualityLineOf(stream(FLAC_24_96, outputQuality = AudioQuality.LOSSLESS), "living", "living", null, PROVIDERS)!!.tier)
    }

    @Test fun whileTheServerHasNotRatedThePathTheTierIsTheShownFormats() {
        val noChain = qualityLineOf(stream(FLAC_24_96, withChain = false), "living", "living", null, PROVIDERS)!!
        assertEquals(QualityTier.HI_RES, noChain.tier)
        assertEquals(FormatParts("FLAC", lossless = true, bitDepth = 24, sampleRate = 96000), noChain.format)
        assertEquals(QualityTier.LOSSLESS, qualityLineOf(stream(FLAC_16_44, playerIds = listOf("patio")), "living", "living", null, PROVIDERS)!!.tier)
        val unrated = stream(FLAC_24_96, inputQuality = AudioQuality.HI_RES, outputQuality = AudioQuality.UNKNOWN)
        assertEquals(QualityTier.HI_RES, qualityLineOf(unrated, "living", "living", null, PROVIDERS)!!.tier)
        val unratedLossy = stream(FLAC_24_96, delivered = AudioFormat("mp3", 44100, 16, bitRate = 320), outputQuality = AudioQuality.UNKNOWN)
        assertNull(qualityLineOf(unratedLossy, "living", "living", null, PROVIDERS)!!.tier)
        assertNull(qualityLineOf(stream(OGG_320, withChain = false), "living", "living", null, PROVIDERS)!!.tier)
        assertEquals(QualityTier.LOSSLESS, qualityLineOf(stream(FLAC_24_96, withChain = false), "living", "living", thisDevice(null), PROVIDERS)!!.tier)
    }

    @Test fun aLossyDeliveryHasNoBadgeWhateverTheServerRatesIt() {
        val mislabelled = stream(FLAC_16_44, delivered = AudioFormat("mulaw", 8000, 16), outputQuality = AudioQuality.LOSSLESS)
        assertNull(qualityLineOf(mislabelled, "living", "living", null, PROVIDERS)!!.tier)
    }

    @Test fun aGroupedSpeakersTierIsItsOwnPaths() {
        val outputs = listOf(
            OutputDetails(listOf("living"), null, FLAC_16_44, AudioFidelity(AudioQuality.LOSSLESS, true)),
            OutputDetails(listOf("kitchen"), null, AudioFormat("mp3", 44100, 16, bitRate = 320), AudioFidelity(AudioQuality.STANDARD, false)),
        )
        assertNull(qualityLineOf(stream(outputs = outputs), "kitchen", "living", null, PROVIDERS)!!.tier)
        assertEquals(QualityTier.LOSSLESS, qualityLineOf(stream(outputs = outputs), "living", "living", null, PROVIDERS)!!.tier)
    }

    @Test fun lossyStreamsHaveNoTierAndShowTheirBitrate() {
        val aac = AudioFormat("aac", 44100, 16, bitRate = 256)
        val line = qualityLineOf(stream(aac, inputQuality = AudioQuality.STANDARD), "living", "living", null, PROVIDERS)!!
        assertNull(line.tier)
        assertEquals(FormatParts("AAC", lossless = false, bitRate = 256), line.format)
        assertNull(qualityLineOf(stream(AudioFormat("mulaw", 8000, 16), delivered = FLAC_16_44), "living", "living", null, PROVIDERS)!!.tier)
    }

    @Test fun onThisDeviceTheTierIsNotHiResOnAnOutputThatTakesItAway() {
        val hiRes = stream(FLAC_24_96, inputQuality = AudioQuality.HI_RES)
        fun tier(output: OutputFormat?) = qualityLineOf(hiRes, "living", "living", thisDevice(output), PROVIDERS)!!.tier
        assertEquals(QualityTier.LOSSLESS, tier(OutputFormat(48000, 16, fromDevice = true)))
        assertEquals(QualityTier.HI_RES, tier(OutputFormat(44100, null, fromDevice = false)), "a depth that is not reported is not taken for 16 bits")
        assertEquals(QualityTier.LOSSLESS, tier(null))
        assertEquals(QualityTier.HI_RES, tier(OutputFormat(48000, 24, fromDevice = true)))
        assertEquals(QualityTier.HI_RES, tier(OutputFormat(96000, 16, fromDevice = true)))
        val hiResAt48k = stream(FLAC_24_48, inputQuality = AudioQuality.HI_RES)
        assertEquals(QualityTier.LOSSLESS, qualityLineOf(hiResAt48k, "living", "living", thisDevice(OutputFormat(96000, 16, true)), PROVIDERS)!!.tier)
        assertEquals(QualityTier.HI_RES, qualityLineOf(hiResAt48k, "living", "living", thisDevice(OutputFormat(48000, 24, true)), PROVIDERS)!!.tier)
    }

    @Test fun overBluetoothNothingHasABadge() {
        val bluetooth = OutputFormat(48000, 24, fromDevice = true, OutputDevice("Headphones", OutputRoute.BLUETOOTH, null, null))
        fun tier(format: AudioFormat, quality: AudioQuality) =
            qualityLineOf(stream(format, inputQuality = quality), "living", "living", thisDevice(bluetooth), PROVIDERS)!!.tier
        assertNull(tier(FLAC_16_44, AudioQuality.LOSSLESS))
        assertNull(tier(FLAC_24_48, AudioQuality.HI_RES))
        assertNull(tier(FLAC_24_48, AudioQuality.UNKNOWN))
        assertNull(qualityLineOf(stream(FLAC_24_96, withChain = false), "living", "living", thisDevice(bluetooth), PROVIDERS)!!.tier)
        assertEquals(QualityTier.HI_RES, originalQualityOf(stream(FLAC_24_96), PROVIDERS)!!.tier)
    }

    @Test fun dsdIsNamedByItsCodecWithoutABitDepth() {
        listOf("dsd_lsbf", "dsd_msbf", "dsd_lsbf_planar", "dsd_msbf_planar").forEach { codec ->
            val line = listed(DSD_64.copy(codecType = codec))!!
            assertEquals(FormatParts("DSD", lossless = true, sampleRate = 352_800), line.format, codec)
            assertEquals(QualityTier.HI_RES, line.tier, codec)
        }
        assertEquals("DSD", listed(AudioFormat("dsf", 352_800, 16))!!.format.codec)
        val playing = qualityLineOf(stream(DSD_64, FLAC_24_48, AudioQuality.HI_RES), "living", "living", thisDevice(OutputFormat(48000, 24, true)), PROVIDERS)!!
        assertEquals(FormatParts("DSD", lossless = true, bitDepth = 24, sampleRate = 48000), playing.format)
        assertEquals(QualityTier.HI_RES, playing.tier)
    }

    @Test fun onThisDeviceTheLineShowsWhatReachesTheOutput() {
        val hiRes = stream(FLAC_24_44, inputQuality = AudioQuality.HI_RES)
        fun format(output: OutputFormat?) = qualityLineOf(hiRes, "living", "living", thisDevice(output), PROVIDERS)!!.format
        assertEquals(FormatParts("FLAC", lossless = true, bitDepth = 16, sampleRate = 48000), format(OutputFormat(48000, 16, fromDevice = true)))
        assertEquals(FormatParts("FLAC", lossless = true, bitDepth = 24, sampleRate = 48000), format(OutputFormat(48000, 24, fromDevice = true)))
        assertEquals(FormatParts("FLAC", lossless = true, bitDepth = 24, sampleRate = 44100), format(OutputFormat(44100, 32, fromDevice = true)))
        assertEquals(FormatParts("FLAC", lossless = true, bitDepth = 24, sampleRate = 48000), format(OutputFormat(48000, null, fromDevice = false)))
        assertEquals(FormatParts("FLAC", lossless = true, sampleRate = 44100), format(null))
        assertEquals(FormatParts("FLAC", lossless = true, bitDepth = 24, sampleRate = 44100), qualityLineOf(hiRes, "living", "living", null, PROVIDERS)!!.format)
    }

    @Test fun anotherSpeakerShowsTheFormatItIsSent() {
        fun format(stream: com.skullpluggery.casaamp.core.model.StreamDetails) = qualityLineOf(stream, "living", "living", null, PROVIDERS)!!.format
        assertEquals(FormatParts("FLAC", lossless = true, bitDepth = 24, sampleRate = 48000), format(stream(FLAC_24_96, delivered = FLAC_24_48, inputQuality = AudioQuality.HI_RES)))
        assertEquals(FormatParts("FLAC", lossless = true, bitDepth = 16, sampleRate = 48000), format(stream(FLAC_24_96, delivered = AudioFormat("s16le", 48000, 16))))
        assertEquals(FormatParts("FLAC", lossless = true, bitDepth = 16, sampleRate = 44100), format(stream(FLAC_16_44, delivered = AudioFormat("f32le", 44100, 32))))
        assertEquals(FormatParts("MP3", lossless = false, bitRate = 320), format(stream(FLAC_16_44, delivered = AudioFormat("mp3", 44100, 16, bitRate = 320))))
        assertEquals(FormatParts("MP3", lossless = false, bitRate = 128), format(stream(AudioFormat("mp3", 44100, 16, bitRate = 128), delivered = FLAC_16_44)))
        assertEquals(FormatParts("FLAC", lossless = true, bitDepth = 24, sampleRate = 96000), format(stream(FLAC_24_96, withChain = false)))
    }

    @Test fun onThisDeviceAnUnseenOutputShowsTheDeliveredRate() {
        val resampled = stream(FLAC_24_96, delivered = FLAC_24_48, inputQuality = AudioQuality.HI_RES)
        val line = qualityLineOf(resampled, "living", "living", thisDevice(null), PROVIDERS)!!
        assertEquals(FormatParts("FLAC", lossless = true, sampleRate = 48000), line.format)
    }

    @Test fun aDepthOfNothingIsNeverShown() {
        val noDepth = stream(FLAC_16_44, delivered = AudioFormat("flac", 44100, 0))
        assertNull(qualityLineOf(noDepth, "living", "living", null, PROVIDERS)!!.format.bitDepth)
        assertNull(qualityLineOf(noDepth, "living", "living", thisDevice(OutputFormat(44100, 24, true)), PROVIDERS)!!.format.bitDepth)
    }

    @Test fun onThisDeviceALossyDeliveryIsWhatIsShown() {
        val line = qualityLineOf(stream(FLAC_16_44, delivered = AudioFormat("mp3", 44100, 16, bitRate = 320)), "living", "living", thisDevice(OutputFormat(48000, 16, true)), PROVIDERS)!!
        assertEquals(FormatParts("MP3", lossless = false, bitRate = 320), line.format)
    }

    @Test fun aLossyStreamHasNoBadgeWhileTheServerHasNotDescribedThePath() {
        val opus = LocalStage(StreamQualityInfo("OPUS", 48000, 16), OutputFormat(48000, 24, fromDevice = true), 100, false)
        val line = qualityLineOf(stream(FLAC_24_48, withChain = false), "living", "living", opus, PROVIDERS)!!
        assertNull(line.tier)
        assertEquals("OPUS", line.format.codec)
    }

    @Test fun onThisDeviceTheDepthShownIsWhatTheDeliveryCarries() {
        val cdAsFloat = stream(FLAC_16_44, delivered = AudioFormat("f32le", 44100, 32))
        val line = qualityLineOf(cdAsFloat, "living", "living", thisDevice(OutputFormat(44100, 24, fromDevice = true)), PROVIDERS)!!
        assertEquals(16, line.format.bitDepth)
    }

    @Test fun theSourceNameIsTheServersOrNothing() {
        assertEquals("Qobuz", qualityLineOf(stream(), "living", "living", null, PROVIDERS)!!.source?.name)
        assertNull(qualityLineOf(stream().copy(provider = "deezer--d"), "living", "living", null, PROVIDERS)!!.source?.name)
    }

    @Test fun theSourceCarriesTheIconToFetchForItsProvider() {
        val qobuz = ProviderSource("Qobuz", ProviderIconRef("", "qobuz", ProviderIconVariant.MONOCHROME))
        assertEquals(qobuz, qualityLineOf(stream(), "living", "living", null, PROVIDERS)!!.source)
        assertEquals(qobuz, listed(FLAC_16_44)!!.source)
        val spotify = listedQualityOf(track(mapping(OGG_320, instance = "spotify--s")), PROVIDERS)!!.source
        assertEquals(ProviderSource("Spotify", ProviderIconRef("", "spotify", ProviderIconVariant.DEFAULT)), spotify)
        assertEquals(ProviderSource("Plex", null), listedQualityOf(track(mapping(FLAC_16_44, instance = "plex--p")), PROVIDERS)!!.source)
    }

    @Test fun nothingToSayGivesNoLine() {
        assertNull(qualityLineOf(null, "living", "living", null, PROVIDERS))
        assertNull(qualityLineOf(stream(source = null), "living", "living", null, PROVIDERS))
        assertNull(qualityLineOf(stream(AudioFormat("?", 44100, 16)), "living", "living", null, PROVIDERS))
    }

    @Test fun listedTiersForEachCodecFamily() {
        listOf("flac", "alac", "wav", "aiff", "wavpack", "ape", "dsf", "s16le", "s24le", "f32le", "pcm").forEach { codec ->
            assertEquals(QualityTier.LOSSLESS, listed(AudioFormat(codec, 44100, 16))!!.tier, codec)
        }
        listOf("mp3", "aac", "ogg", "vorbis", "opus", "m4a", "mp4", "wma", "ac3", "alaw").forEach { codec ->
            val quality = listed(AudioFormat(codec, 44100, 16, bitRate = 256))!!
            assertNull(quality.tier, codec)
            assertEquals(256, quality.format.bitRate, codec)
            assertNull(quality.format.bitDepth, codec)
        }
        assertEquals(QualityTier.LOSSLESS, listed(AudioFormat("ogg", 44100, 16, codecType = "flac"))!!.tier)
        assertEquals("FLAC", listed(AudioFormat("ogg", 44100, 16, codecType = "flac"))!!.format.codec)
        assertEquals(FormatParts("PCM", lossless = true, bitDepth = 32, sampleRate = 48000, isFloat = true), listed(AudioFormat("f32le", 48000, 32))!!.format)
    }

    @Test fun anUnknownCodecIsUnknownNotLossy() {
        listOf("dtshd", "dtsx", "mpeg", "nut", "future_codec").forEach { codec ->
            assertNull(listed(AudioFormat(codec, 48000, 24, bitRate = 1500)), codec)
            assertNull(qualityLineOf(stream(AudioFormat(codec, 48000, 24)), "living", "living", null, PROVIDERS), codec)
        }
    }

    @Test fun listedHiResThresholds() {
        assertEquals(QualityTier.LOSSLESS, listed(AudioFormat("flac", 48000, 16))!!.tier)
        assertEquals(QualityTier.HI_RES, listed(AudioFormat("flac", 44100, 24))!!.tier)
        assertEquals(QualityTier.HI_RES, listed(AudioFormat("flac", 88200, 16))!!.tier)
        assertEquals(FormatParts("FLAC", lossless = true, bitDepth = 24, sampleRate = 96000), listed(FLAC_24_96)!!.format)
    }

    @Test fun theBestOfSeveralMappingsIsTheOneMusicAssistantPlaysFirst() {
        val both = track(mapping(OGG_320, instance = "spotify--s"), mapping(FLAC_24_96))
        val best = listedQualityOf(both, PROVIDERS)!!
        assertEquals(QualityTier.HI_RES, best.tier)
        assertEquals("Qobuz", best.source?.name)

        val local = mapping(FLAC_16_44, instance = "filesystem_local--x", domain = "filesystem_local")
        assertEquals("My Music", listedQualityOf(track(mapping(FLAC_16_44), local), PROVIDERS)!!.source?.name)
        val inLibrary = mapping(FLAC_16_44, instance = "tidal--t", inLibrary = true)
        assertEquals("Tidal", listedQualityOf(track(mapping(FLAC_16_44), inLibrary), PROVIDERS)!!.source?.name)
        assertEquals("Qobuz", listedQualityOf(track(mapping(FLAC_16_44), mapping(FLAC_16_44, instance = "tidal--t")), PROVIDERS)!!.source?.name)

        val plex = mapping(FLAC_16_44, instance = "plex--p")
        assertEquals("Plex", listedQualityOf(track(mapping(FLAC_16_44), plex), PROVIDERS)!!.source?.name)
        val localFiles = mapping(FLAC_16_44, instance = "filesystem_local--x", domain = "filesystem_local")
        val plexInLibrary = mapping(FLAC_16_44, instance = "plex--p", inLibrary = true)
        assertEquals("Plex", listedQualityOf(track(plexInLibrary, localFiles), PROVIDERS)!!.source?.name)

        val unavailable = track(mapping(FLAC_24_96, available = false), mapping(OGG_320, instance = "spotify--s"))
        assertEquals("Spotify", listedQualityOf(unavailable, PROVIDERS)!!.source?.name)
    }

    private val files = mapping(FLAC_24_96, instance = "filesystem_local--x")
    private val onSpotify = mapping(FLAC_16_44, instance = "spotify--s")

    @Test fun aSourceThatIsNotAvailableNowIsPlayedLast() {
        val withoutFiles = PROVIDERS.copy(playable = setOf("spotify--other", "spotify"))
        assertEquals("My Music", listedQualityOf(track(files, onSpotify), PROVIDERS)!!.source?.name)
        assertEquals("Spotify", listedQualityOf(track(files, onSpotify), withoutFiles)!!.source?.name)
        assertEquals("My Music", listedQualityOf(track(files), withoutFiles)!!.source?.name)
    }

    @Test fun aTrackInTheLibraryPlaysFromTheLibraryItemsSourcesAlone() {
        val listed = track(files)
        assertEquals("Spotify", trackQualityOf(listed, track(onSpotify), PROVIDERS)!!.source?.name)
        assertEquals("My Music", trackQualityOf(listed, null, PROVIDERS)!!.source?.name)
        assertEquals("My Music", trackQualityOf(listed, track(), PROVIDERS)!!.source?.name)
    }

    @Test fun itemsWithoutUsableDataGiveNothing() {
        assertNull(listedQualityOf(track(), PROVIDERS))
        assertNull(listedQualityOf(track(mapping(null)), PROVIDERS))
        assertNull(listedQualityOf(track(mapping(AudioFormat())), PROVIDERS))
        assertNull(listedQualityOf(track(mapping(FLAC_16_44, available = false)), PROVIDERS))
    }

    @Test fun aListedSourceWithoutAKnownNameStillRates() {
        val quality = listedQualityOf(track(mapping(FLAC_16_44, instance = "deezer--d")), PROVIDERS)!!
        assertEquals(QualityTier.LOSSLESS, quality.tier)
        assertNull(quality.source?.name)
    }

    private val unlistedAlbum = track(mapping(AudioFormat("?", 44100, 16), instance = "filesystem_local--x")).copy(mediaType = MediaType.ALBUM)

    private fun albumOf(vararg formats: AudioFormat) = albumQualityOf(unlistedAlbum, formats.map { track(mapping(it)) }, PROVIDERS)

    @Test fun anAlbumsOwnFormatWinsOverItsTracks() {
        val album = track(mapping(FLAC_16_44)).copy(mediaType = MediaType.ALBUM)
        assertEquals(listedQualityOf(album, PROVIDERS), albumQualityOf(album, listOf(track(mapping(FLAC_24_96))), PROVIDERS))
    }

    @Test fun anAlbumThatListsOnlyOneOfItsSourcesTakesTheBetterOfThatAndItsTracks() {
        val local = "filesystem_local--x"
        val spotify = mapping(FLAC_16_44, instance = "spotify--s")
        val album = track(spotify, mapping(AudioFormat("?", 44100, 16), instance = local)).copy(mediaType = MediaType.ALBUM)
        fun quality(vararg formats: AudioFormat) = albumQualityOf(album, formats.map { track(mapping(it, instance = local)) }, PROVIDERS)!!
        assertEquals(listedQualityOf(track(mapping(FLAC_24_96, instance = local)), PROVIDERS), quality(FLAC_24_96, FLAC_24_96))
        assertEquals("My Music", quality(FLAC_16_44).source?.name)
        val fromSpotify = listedQualityOf(track(spotify), PROVIDERS)
        assertEquals(fromSpotify, quality(FLAC_24_96, OGG_320))
        assertEquals(fromSpotify, quality())
    }

    @Test fun aSourceThatIsNotAvailableDoesNotMakeTheListingIncomplete() {
        val album = track(mapping(FLAC_16_44), mapping(AudioFormat(), instance = "filesystem_local--x", available = false))
        assertEquals(listed(FLAC_16_44), albumQualityOf(album, listOf(track(mapping(FLAC_24_96))), PROVIDERS))
    }

    @Test fun anAlbumWithoutAFormatTakesTheOneItsTracksShare() {
        assertEquals(listed(FLAC_24_96), albumOf(FLAC_24_96, FLAC_24_96))
        assertEquals(QualityTier.HI_RES, albumOf(FLAC_24_96, FLAC_24_96)?.tier)
    }

    @Test fun anAlbumOfMixedTracksTakesTheLowest() {
        assertEquals(listed(FLAC_16_44), albumOf(FLAC_24_96, FLAC_16_44, FLAC_24_96))
        assertEquals(listed(AudioFormat("flac", 48000, 24)), albumOf(FLAC_24_96, AudioFormat("flac", 48000, 24)))
        assertEquals(listed(OGG_320), albumOf(FLAC_16_44, OGG_320, FLAC_24_96))
    }

    @Test fun tracksWithoutAFormatSayNothingAboutTheAlbum() {
        assertEquals(listed(FLAC_24_96), albumOf(AudioFormat("?", 44100, 16), FLAC_24_96))
        assertNull(albumOf(AudioFormat("?", 44100, 16)))
        assertNull(albumOf())
    }
}
