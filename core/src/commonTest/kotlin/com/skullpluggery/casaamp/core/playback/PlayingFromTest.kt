package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.PlayerQueue
import com.skullpluggery.casaamp.core.model.ProviderMapping
import com.skullpluggery.casaamp.core.model.QueueItem
import com.skullpluggery.casaamp.core.model.QueueItemOrigin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlayingFromTest {
    private fun item(type: MediaType, id: String, name: String, provider: String = "library") =
        MediaItem(itemId = id, provider = provider, name = name, uri = "$provider://${type.name.lowercase()}/$id", mediaType = type)

    private fun mix(seed: String, name: String) = item(MediaType.PLAYLIST, seed, "$name Endless Mix", provider = "radio_playlist")

    private val album = item(MediaType.ALBUM, "21", "Midnight Avenue")
    private val playlist = item(MediaType.PLAYLIST, "4", "Night Drive")
    private val playing = QueueItem("1", "q", mediaItem = item(MediaType.TRACK, "2", "Neon Rain"))

    private fun queue(vararg sources: MediaItem) = PlayerQueue("q", currentItem = playing, sources = sources.toList())

    @Test fun namesTheOneSourceAndItsPage() =
        assertEquals(PlayingFrom("Night Drive", endless = false, page = playlist), playingFromOf(queue(playlist)))

    @Test fun severalSourcesAreNamedWithoutAPage() =
        assertEquals(PlayingFrom("Night Drive, Midnight Avenue", endless = false, page = null), playingFromOf(queue(playlist, album)))

    @Test fun theOriginOfTheItemThatPlaysWins() {
        val queue = queue(playlist, album)
        assertEquals(album, playingFromOf(queue.copy(currentItem = playing.copy(origin = QueueItemOrigin(album))))?.page)
        assertEquals("Night Drive, Midnight Avenue", playingFromOf(queue.copy(currentItem = playing.copy(origin = QueueItemOrigin(null))))?.name)
    }

    @Test fun aTrackAutoplayAddedIsNotFromTheQueuesSources() =
        assertNull(playingFromOf(queue(playlist).copy(currentItem = playing.copy(addedByAutoplay = true))))

    @Test fun anEndlessMixIsNamedAfterItsSeedAndOpensIt() {
        val from = playingFromOf(queue(mix("spotify--1://artist/a/5", "The Lanterns")).copy(isDynamic = true))
        assertEquals(PlayingFrom("The Lanterns", endless = true, page = item(MediaType.ARTIST, "a/5", "The Lanterns", "spotify--1")), from)
    }

    @Test fun anEndlessMixOfATrackOrOfSomethingUnreadableOpensNothing() =
        listOf("library://track/2", "library%3A%2F%2Fartist%2F5").forEach { seed ->
            assertEquals(PlayingFrom("Neon Rain", endless = true, page = null), playingFromOf(queue(mix(seed, "Neon Rain")).copy(isDynamic = true)))
        }

    private val artist = item(MediaType.ARTIST, "5", "The Lanterns")
    private val guest = item(MediaType.ARTIST, "6", "Zoë Vale")
    private val credited = playing.copy(mediaItem = playing.mediaItem!!.copy(album = album, artists = listOf(artist, guest)))

    private fun namedByTrack(vararg sources: MediaItem, endless: Boolean = false) =
        assertNotNull(playingFromOf(queue(*sources).copy(currentItem = credited, isDynamic = endless))).namedByTrack

    @Test fun theTracksOwnAlbumIsNamedByTheTrack() {
        assertTrue(namedByTrack(album))
        assertTrue(namedByTrack(item(MediaType.ALBUM, "x9", "midnight avenue", provider = "spotify--1")))
        val mapped = item(MediaType.ALBUM, "x9", "Midnight Avenue (Remastered)", provider = "spotify--1")
            .copy(providerMappings = listOf(ProviderMapping(itemId = "21", providerDomain = "library", providerInstance = "library")))
        assertTrue(namedByTrack(mapped))
    }

    @Test fun anyOfTheTracksArtistsIsNamedByTheTrack() {
        assertTrue(namedByTrack(artist))
        assertTrue(namedByTrack(item(MediaType.ARTIST, "x6", "Zoe Vale", provider = "spotify--1")))
    }

    @Test fun anotherSourceIsNotNamedByTheTrack() = listOf(
        playlist,
        item(MediaType.PLAYLIST, "21", "Midnight Avenue"),
        item(MediaType.ALBUM, "22", "Hollow Gardens"),
        item(MediaType.ALBUM, "5", "The Lanterns"),
        item(MediaType.ARTIST, "7", "Paper Harbour"),
    ).forEach { assertFalse(namedByTrack(it), it.uri) }

    @Test fun anEndlessMixIsNotNamedByTheTrack() {
        assertFalse(namedByTrack(mix("library://artist/5", "The Lanterns"), endless = true))
        assertFalse(namedByTrack(mix("library://album/21", "Midnight Avenue"), endless = true))
    }

    @Test fun severalSourcesAreNamedByTheTrackOnlyWhenAllAre() {
        assertTrue(namedByTrack(album, artist))
        assertFalse(namedByTrack(album, playlist))
    }

    @Test fun isAbsentWithoutASourceOrWithNothingPlaying() {
        assertNull(playingFromOf(queue()))
        assertNull(playingFromOf(queue(playlist).copy(currentItem = null)))
        assertNull(playingFromOf(queue(playing.mediaItem!!)))
    }

    @Test fun aServerThatSendsNoOrUnreadableSourcesStillHasItsQueue() {
        listOf("", ""","sources":null""", ""","sources":"x"""", ""","sources":[{"name":"No id"}]""").forEach { sources ->
            val queue = maJson.decodeFromString(PlayerQueue.serializer(), """{"queue_id":"q","current_item":{"queue_item_id":"1","queue_id":"q"}$sources}""")
            assertNull(playingFromOf(queue))
        }
        val sent = """{"queue_id":"q","current_item":{"queue_item_id":"1","queue_id":"q","origin":null},"sources":[{"item_id":"9","provider":"library","name":"A Podcast","uri":"library://podcast/9","media_type":"podcast"}]}"""
        val from = assertNotNull(playingFromOf(maJson.decodeFromString(PlayerQueue.serializer(), sent)))
        assertEquals("A Podcast" to MediaType.PODCAST, from.name to from.page?.mediaType)
        val episode = MediaItem("e", "files--1", uri = "files--1://podcast_episode/e", mediaType = MediaType.PODCAST_EPISODE, podcast = MediaItem("9", "library", "A Podcast", mediaType = MediaType.PODCAST))
        val queue = maJson.decodeFromString(PlayerQueue.serializer(), sent)
        assertEquals(true, playingFromOf(queue.copy(currentItem = queue.currentItem?.copy(mediaItem = episode)))?.namedByTrack)
    }
}
