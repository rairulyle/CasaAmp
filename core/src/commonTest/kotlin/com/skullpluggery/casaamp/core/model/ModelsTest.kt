package com.skullpluggery.casaamp.core.model

import com.skullpluggery.casaamp.core.Fixtures
import com.skullpluggery.casaamp.core.api.maJson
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
        val item = maJson.decodeFromString<MediaItem>("""{"item_id":"9","media_type":"podcast_episode"}""")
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
        assertEquals("Afterglow", playing.nextItem?.title)
        assertEquals(1, playing.currentIndex)
        assertNull(queues[1].currentIndex)
        assertEquals(PlaybackState.IDLE, queues[1].state)
    }
}
