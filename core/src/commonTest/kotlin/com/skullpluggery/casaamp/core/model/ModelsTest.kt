package com.skullpluggery.casaamp.core.model

import com.skullpluggery.casaamp.core.AudioFixtures
import com.skullpluggery.casaamp.core.Fixtures
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.library.artistPage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private fun parse(json: String) = maJson.parseToJsonElement(json)

private fun thumb(path: String, type: String = "thumb") = MediaImage(type = type, path = path, provider = "p")

class ModelsTest {
    @Test fun decodesPlayersFromFixture() {
        val players = decodeList<Player>(parse(Fixtures.PLAYERS))
        assertEquals(listOf("Living Room", "Kitchen", "Patio", "Office", "Web Browser"), players.map { it.name })
        assertEquals(
            listOf(PlaybackState.PLAYING, PlaybackState.IDLE, PlaybackState.IDLE, PlaybackState.IDLE, PlaybackState.IDLE),
            players.map { it.playbackState },
        )
        assertEquals(listOf(35, 20, null, 50, 100), players.map { it.volumeLevel })
        assertEquals(listOf(false, false, false, true, true), players.map { it.hideInUi })
        assertEquals(listOf(false, false, false, false, true), players.map { it.private })
        assertEquals(listOf(true, true, false, true, true), players.map { it.available })
        val living = players.first()
        assertEquals("Neon Rain", living.currentMedia?.title)
        assertEquals("qi-2", living.currentMedia?.queueItemId)
        assertEquals("living", living.activeSource)
        assertEquals(listOf("kitchen"), living.canGroupWith)
        assertEquals(true, players[1].volumeMuted)
    }

    @Test fun unknownEnumValueFallsBack() {
        val player = maJson.decodeFromString<Player>("""{"player_id":"p","playback_state":"buffering"}""")
        assertEquals(PlaybackState.UNKNOWN, player.playbackState)
        val item = maJson.decodeFromString<MediaItem>("""{"item_id":"9","media_type":"sound_effect"}""")
        assertEquals(MediaType.UNKNOWN, item.mediaType)
        val queue = maJson.decodeFromString<PlayerQueue>("""{"queue_id":"q","repeat_mode":"sometimes","state":null}""")
        assertEquals(RepeatMode.UNKNOWN to PlaybackState.UNKNOWN, queue.repeatMode to queue.state)
    }

    @Test fun missingOptionalKeysUseDefaults() {
        val player = maJson.decodeFromString<Player>("""{"player_id":"p","name":"Den"}""")
        assertEquals("Den", player.name)
        assertEquals(PlaybackState.UNKNOWN, player.playbackState)
        assertEquals(emptyList(), player.groupMembers)
        assertNull(player.volumeLevel)
        assertNull(player.currentMedia)
    }

    @Test fun aBookIsByItsAuthorsWhetherArtistsOrNames() {
        val book = maJson.decodeFromString<MediaItem>(
            """{"item_id":"4","media_type":"audiobook","authors":[{"item_id":"9","name":"Ada Quill","media_type":"artist"},"Bo Fen",null,{"item_id":"8"}],
                "narrators":["Cy Moss"],"fully_played":null,"resume_position_ms":754500.0,
                "metadata":{"chapters":[{"position":2,"name":"Two","start":60.5,"end":null},{"position":1,"name":"One","start":0},7]}}""",
        )
        assertEquals("Ada Quill, Bo Fen", book.byline)
        assertEquals(listOf("Cy Moss"), book.narrators)
        assertEquals(754_500, book.resumePositionMs)
        assertEquals(listOf(Chapter(1, "One", 0.0), Chapter(2, "Two", 60.5)), book.chapters)
        val bare = maJson.decodeFromString<MediaItem>("""{"item_id":"4","media_type":"audiobook","authors":null,"metadata":{"chapters":null}}""")
        assertEquals("" to emptyList(), bare.byline to bare.chapters)
    }

    @Test fun anEpisodeIsByItsPodcastAndAPodcastByItsPublisher() {
        val episode = maJson.decodeFromString<MediaItem>(
            """{"item_id":"e","media_type":"podcast_episode","position":3,"podcast":{"item_id":"p","name":"The Kettle Hour","media_type":"podcast","image":{"proxy_id":"abc"}}}""",
        )
        assertEquals("The Kettle Hour" to "abc", episode.byline to episode.art?.proxyId)
        assertEquals("Kettle House", maJson.decodeFromString<MediaItem>("""{"item_id":"p","media_type":"podcast","publisher":"Kettle House"}""").byline)
    }

    @Test fun aPlaylistCarriesItsOwner() {
        assertEquals("dev", maJson.decodeFromString<MediaItem>(Fixtures.PLAYLIST_SUMMARY).owner)
        assertEquals("", maJson.decodeFromString<MediaItem>(Fixtures.ARTIST_SUMMARY).owner)
    }

    @Test fun oneBadElementIsSkipped() {
        val list = parse("[${Fixtures.KITCHEN}, 42, {\"name\":\"no id\"}, ${Fixtures.PATIO}]")
        assertEquals(listOf("kitchen", "patio"), decodeList<Player>(list).map { it.playerId })
        assertEquals(emptyList(), decodeList<Player>(parse("""{"player_id":"p"}""")))
        assertEquals(emptyList(), decodeList<Player>(null))
    }

    @Test fun queueItemTitleAndSubtitle() {
        val items = decodeList<QueueItem>(parse(Fixtures.QUEUE_ITEMS))
        assertEquals(6, items.size)
        assertEquals("Neon Rain", items[1].title)
        assertEquals("The Lanterns · Midnight Avenue", items[1].subtitle)
        assertEquals("Night Radio", items[5].title)
        assertEquals("", items[5].subtitle)
        val format = items[1].streamDetails?.audioFormat
        assertEquals(AudioFormat("flac", 96000, 24, 2), format)
    }

    @Test fun audioFormatDefaultsMatchTheServer() {
        assertEquals(AudioFormat("?", 44100, 16, 2), maJson.decodeFromString<AudioFormat>("{}"))
    }

    @Test fun queueItemTitleFallsBackToNameWhenMediaItemNameIsEmpty() {
        val item = QueueItem(queueItemId = "i", queueId = "q", name = "Night Radio", mediaItem = MediaItem(itemId = "r"))
        assertEquals("Night Radio", item.title)
    }

    @Test fun artPrefersItemImageThenThumbThenAlbum() {
        val own = thumb("own")
        val album = MediaItem(itemId = "a", image = thumb("album"))
        val images = Metadata(images = listOf(thumb("fanart", type = "fanart"), thumb("thumb")))
        val full = MediaItem(itemId = "t", image = own, metadata = images, album = album)
        assertEquals(own, full.art)
        assertEquals(thumb("thumb"), full.copy(image = null).art)
        val onlyFanart = Metadata(images = listOf(thumb("fanart", type = "fanart")))
        assertEquals(thumb("fanart", type = "fanart"), full.copy(image = null, metadata = onlyFanart).art)
        assertEquals(thumb("album"), full.copy(image = null, metadata = null).art)
        assertNull(MediaItem(itemId = "x").art)

        val items = decodeList<QueueItem>(parse(Fixtures.QUEUE_ITEMS))
        assertEquals(Fixtures.ALBUM_PROXY_ID, items[0].art?.proxyId)
        assertEquals(Fixtures.PROXY_ID, items[1].art?.proxyId)
        assertNull(items[5].art)
    }

    @Test fun positionInterpolatesOnlyWhilePlaying() {
        val queue = PlayerQueue(
            queueId = "q",
            elapsedTime = 10.0,
            elapsedTimeLastUpdated = 100.0,
            playbackSpeed = 1.0,
            state = PlaybackState.PLAYING,
        )
        assertEquals(14.5, queue.positionAt(104.5))
        assertEquals(10.0, queue.copy(state = PlaybackState.PAUSED).positionAt(104.5))
        assertEquals(10.0, queue.positionAt(95.0))
        val short = queue.copy(currentItem = QueueItem(queueItemId = "i", queueId = "q", duration = 12))
        assertEquals(12.0, short.positionAt(104.5))
        assertEquals(0.0, queue.copy(elapsedTime = -3.0).positionAt(100.0))
    }

    @Test fun decodesQueuesFromFixture() {
        val queues = decodeList<PlayerQueue>(parse(Fixtures.QUEUES))
        assertEquals(listOf("living", "kitchen"), queues.map { it.queueId })
        val playing = queues[0]
        assertEquals(6, playing.itemCount)
        assertEquals(RepeatMode.ALL, playing.repeatMode)
        assertEquals("qi-2", playing.currentItem?.queueItemId)
        assertEquals(1, playing.currentIndex)
        assertNull(queues[1].currentIndex)
        assertEquals(PlaybackState.IDLE, queues[1].state)
    }

    @Test fun decodesAProcessingChain() {
        val details = maJson.decodeFromString<StreamDetails>(AudioFixtures.streamDetails(AudioFixtures.CHAIN))
        assertEquals("qobuz--a1", details.provider)
        val chain = details.audioProcessing!!
        assertEquals(AudioFidelity(AudioQuality.HI_RES, null), chain.inputFidelity)
        val queue = chain.queueProcessing!!
        assertEquals(AudioFormat("f32le", 96000, 32, 2), queue.pcmFormat)
        assertEquals(
            Normalization(NormalizationMode.MEASUREMENT_ONLY, MeasurementSource.TRACK, -17.0, -11.2, -5.8),
            queue.normalization,
        )
        assertEquals(1.0, queue.playbackSpeed)
        assertEquals(CrossfadeMode.STANDARD_CROSSFADE, queue.crossfadeMode)
        assertEquals(false, queue.overlayActive)
        assertEquals(2, chain.outputs.size)
        val first = chain.outputs[0]
        assertEquals(listOf("living", "kitchen"), first.playerIds)
        assertEquals(DspDetails(DspState.ENABLED, 0.0, -1.5, listOf(DspFilter(DspFilterType.PARAMETRIC_EQ, true))), first.dsp)
        assertEquals(AudioFormat("flac", 48000, 24, 2), first.outputFormat)
        assertEquals(AudioFidelity(AudioQuality.HI_RES, false), first.fidelity)
        val second = chain.outputs[1]
        assertEquals(listOf(null, "FL"), chain.outputs.map { it.sourceChannel })
        assertEquals(AudioFormat("mp3", 44100, 16, 2, bitRate = 320), second.outputFormat)
        assertEquals(AudioQuality.STANDARD, second.fidelity.quality)
    }

    @Test fun aVoiceOverTransitionDecodes() {
        val json = AudioFixtures.streamDetails(AudioFixtures.CHAIN.replace("\"standard_crossfade\"", "\"voice_over\""))
        assertEquals(CrossfadeMode.VOICE_OVER, maJson.decodeFromString<StreamDetails>(json).audioProcessing?.queueProcessing?.crossfadeMode)
    }

    @Test fun unknownEnumsAndMissingKeysInAChainDecode() {
        val future = AudioFixtures.CHAIN
            .replace("\"hi_res\"", "\"future\"")
            .replace("\"measurement_only\"", "\"future\"")
            .replace("\"track\"", "\"future\"")
            .replace("\"standard_crossfade\"", "\"future\"")
            .replace("\"enabled\"", "\"future\"")
            .replace("{\"input_fidelity\"", "{\"future\":true,\"input_fidelity\"")
        val chain = maJson.decodeFromString<StreamDetails>(AudioFixtures.streamDetails(future)).audioProcessing!!
        assertEquals(AudioQuality.UNKNOWN, chain.inputFidelity.quality)
        assertEquals(NormalizationMode.UNKNOWN, chain.queueProcessing?.normalization?.mode)
        assertEquals(MeasurementSource.UNKNOWN, chain.queueProcessing?.normalization?.measurementSource)
        assertEquals(CrossfadeMode.UNKNOWN, chain.queueProcessing?.crossfadeMode)
        assertEquals(DspState.UNKNOWN, chain.outputs[0].dsp?.state)
        assertEquals(AudioQuality.UNKNOWN, chain.outputs[0].fidelity.quality)

        val empty = maJson.decodeFromString<AudioProcessing>("{}")
        assertEquals(AudioProcessing(AudioFidelity(AudioQuality.UNKNOWN, null), null, emptyList()), empty)
        val bare = maJson.decodeFromString<QueueProcessing>("{}")
        assertEquals(QueueProcessing(null, null, null, CrossfadeMode.UNKNOWN, false), bare)
        assertEquals(OutputDetails(emptyList(), null, null, AudioFidelity(AudioQuality.UNKNOWN, null)), maJson.decodeFromString("{}"))
    }

    @Test fun aChainWithAnUnknownFilterTypeStillDecodes() {
        val chain = AudioFixtures.CHAIN.replace("\"parametric_eq\"", "\"time_machine\"")
        val details = maJson.decodeFromString<StreamDetails>(AudioFixtures.streamDetails(chain))
        assertEquals(listOf(DspFilter(DspFilterType.UNKNOWN, true)), details.audioProcessing?.outputs?.get(0)?.dsp?.filters)
    }

    @Test fun aChainOfTheWrongShapeIsDroppedWithoutLosingTheStream() {
        val details = maJson.decodeFromString<StreamDetails>(AudioFixtures.streamDetails("\"soon\""))
        assertNull(details.audioProcessing)
        assertEquals("qobuz--a1", details.provider)
        assertNull(maJson.decodeFromString<StreamDetails>(AudioFixtures.streamDetails(null)).audioProcessing)
    }

    @Test fun audioFormatCarriesCodecAndBitRate() {
        val format = maJson.decodeFromString<AudioFormat>(AudioFixtures.format("ogg", 44100, 16, codec = "flac", bitRate = 0))
        assertEquals("flac", format.codecType)
        assertEquals(0, format.bitRate)
        assertEquals(0, maJson.decodeFromString<AudioFormat>("""{"content_type":"mp3","bit_rate":null}""").bitRate)
    }

    @Test fun mediaItemsCarryTheirProviderMappings() {
        val album = maJson.decodeFromString<MediaItem>(Fixtures.ALBUM_FULL)
        val mapping = album.providerMappings.single()
        assertEquals("filesystem_local", mapping.providerDomain)
        assertEquals("filesystem--x", mapping.providerInstance)
        assertEquals(true, mapping.available)
        assertEquals(true, mapping.inLibrary)
        assertEquals(AudioFormat("flac", 44100, 16, 2), mapping.audioFormat)
        assertEquals(emptyList(), maJson.decodeFromString<MediaItem>("""{"item_id":"1"}""").providerMappings)
    }

    @Test fun oneMalformedArtistOrImageDoesNotCostTheItem() {
        val item = maJson.decodeFromString<MediaItem>(
            """{"item_id":"1","name":"Kept","artists":[{"name":"No id"},{"item_id":"5","name":"The Lanterns"}],""" +
                """"metadata":{"images":[{"type":"thumb","path":["odd"]},{"type":"thumb","path":"/a.jpg","provider":"p"}],"lyrics":"la"}}""",
        )
        assertEquals("The Lanterns", item.artistNames)
        assertEquals(thumb("/a.jpg"), item.art)
        assertEquals("la", item.metadata?.lyrics)
        assertEquals(emptyList(), maJson.decodeFromString<MediaItem>("""{"item_id":"1","artists":null}""").artists)
    }

    @Test fun theArtistAfterAnUnreadableOneIsNotTakenForTheMainArtist() {
        val second = """{"item_id":"5","provider":"library","name":"The Lanterns","media_type":"artist"}"""
        val item = maJson.decodeFromString<MediaItem>("""{"item_id":"1","artists":[{"name":"No id"},$second]}""")
        assertEquals("The Lanterns", item.artistNames)
        assertNull(item.artistPage)
        assertEquals("5", maJson.decodeFromString<MediaItem>("""{"item_id":"1","artists":[$second,7]}""").artistPage?.itemId)
    }

    @Test fun aListThatIsNoneIsCountedAndNullIsNot() {
        val seen = mutableListOf<Pair<String, Int>>()
        onUnreadable = { type, count -> seen += type to count }
        try {
            assertEquals(emptyList(), decodeList<MediaItem>(parse("""{"item_id":"1"}""")))
            assertEquals(emptyList(), decodeList<MediaItem>(parse("null")))
            assertEquals(emptyList(), decodeList<MediaItem>(null))
        } finally {
            onUnreadable = null
        }
        assertEquals(listOf("MediaItem" to 1), seen)
    }

    @Test fun unreadableElementsAreCounted() {
        val seen = mutableListOf<Pair<String, Int>>()
        onUnreadable = { type, count -> seen += type to count }
        try {
            decodeList<MediaItem>(parse("""[{"item_id":"1","artists":[{"name":"No id"}]},{"name":"No id"},7]"""))
        } finally {
            onUnreadable = null
        }
        assertEquals(listOf("MediaItem" to 1, "MediaItem" to 2), seen)
    }

    @Test fun oneMalformedProviderMappingDoesNotCostTheItem() {
        val good = """{"item_id":"a","provider_domain":"qobuz","provider_instance":"qobuz--1","audio_format":{"content_type":"flac"}}"""
        val item = maJson.decodeFromString<MediaItem>(
            """{"item_id":"1","name":"Kept","provider_mappings":[$good,42,{"audio_format":"flac"},{"available":"maybe"}]}""",
        )
        assertEquals("Kept", item.name)
        assertEquals(listOf("qobuz--1"), item.providerMappings.map { it.providerInstance })
        assertEquals(emptyList(), maJson.decodeFromString<MediaItem>("""{"item_id":"1","provider_mappings":"soon"}""").providerMappings)
    }
}
