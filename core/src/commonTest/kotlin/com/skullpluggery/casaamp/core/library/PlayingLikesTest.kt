package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.PlayerMedia
import com.skullpluggery.casaamp.core.model.PlayerQueue
import com.skullpluggery.casaamp.core.model.QueueItem
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.playback.StationSong
import com.skullpluggery.casaamp.core.playback.nowPlayingOf
import com.skullpluggery.casaamp.core.playback.sourceOf
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private fun item(type: MediaType, id: String, provider: String = "library") =
    MediaItem(id, provider, uri = "$provider://${type.name.lowercase()}/$id", mediaType = type)

private val station = item(MediaType.RADIO, "1")
private val song = StationSong("The Lanterns", "Paper Boats")

private fun playing(media: MediaItem, artist: String? = song.artist, title: String? = song.title): NowPlaying {
    val player = Player("p", currentMedia = PlayerMedia(title = title, artist = artist))
    val queue = PlayerQueue("p", currentItem = QueueItem("1", "p", mediaItem = media))
    return nowPlayingOf(sourceOf(player, listOf(player), mapOf("p" to queue)), "")
}

@OptIn(ExperimentalCoroutinesApi::class)
class PlayingLikesTest {
    private val server = FakeMaServer()
    private val now = MutableStateFlow<NowPlaying?>(playing(station))
    private val lookups = mutableListOf<Boolean>()
    private val liked = mutableListOf<String>()
    private var inLibrary: String? = null
    private var onService: String? = null

    private fun json(uri: String) = uri.split("://", "/").let { (provider, type, id) ->
        """{"item_id":"$id","provider":"$provider","uri":"$uri","media_type":"$type","favorite":${if (uri in liked) true else null}}"""
    }

    private suspend fun TestScope.playingLikes(hello: String = FakeMaServer.HELLO_2_11_1): PlayingLikes {
        server.helloJson = hello
        server.on("players/currently_playing_track") { args ->
            val libraryOnly = args?.get("library_only") == JsonPrimitive(true)
            lookups += libraryOnly
            Reply.Ok((inLibrary ?: onService.takeUnless { libraryOnly })?.let { maJson.parseToJsonElement(json(it)) })
        }
        server.on("music/get_library_item") { args ->
            fun arg(name: String) = (args?.get(name) as JsonPrimitive).content
            val uri = "${arg("provider_instance_id_or_domain")}://${arg("media_type")}/${arg("item_id")}"
            Reply.Ok(if (uri.startsWith("library") || uri in liked) maJson.parseToJsonElement(json(uri)) else null)
        }
        server.on("music/favorites/set_item") { args ->
            val uri = (args?.get("item") as JsonPrimitive).content
            if (args["favorite"] == JsonPrimitive(true)) liked += uri else liked -= uri
            Reply.Ok(null)
        }
        server.on("music/favorites/add_item") { args ->
            liked += (args?.get("item") as JsonPrimitive).content
            Reply.Ok(null)
        }
        val signedIn = signedIn(server)
        val likes = Likes(signedIn.client, signedIn.session, backgroundScope)
        return PlayingLikes(signedIn.client, likes, now, backgroundScope).also { runCurrent() }
    }

    private suspend fun TestScope.press(likes: PlayingLikes) = likes.toggle(likes.current.value!!).also { runCurrent() }

    /* A queue holds what whoever filled it thought of a track then. */
    @Test fun aQueueSaysNothingOfADislike() = runTest {
        val track = item(MediaType.TRACK, "7")
        val shown = listOf(false, null, true).map { favorite ->
            now.value = playing(track.copy(favorite = favorite))
            val item = playingLikes().current.value?.item!!
            KnownLikes(canDislike = true).let { it.isDisliked(item) to it.isLiked(item) }
        }
        assertEquals(listOf(false to false, false to false, false to true), shown)
    }

    @Test fun aTrackIsLikedItself() = runTest {
        val track = item(MediaType.TRACK, "7")
        now.value = playing(track)
        val likes = playingLikes()
        assertEquals(track.uri, likes.current.value?.item?.uri)
        assertNull(likes.current.value?.song)
        press(likes)
        assertEquals(listOf(track.uri), liked.toList())
        assertEquals(emptyList(), lookups.toList())
    }

    @Test fun aSongOfTheLibraryIsKnownBeforeAnyPress() = runTest {
        inLibrary = "library://track/7"
        val likes = playingLikes()
        assertEquals(song, likes.current.value?.song)
        assertEquals("library://track/7", likes.current.value?.item?.uri)
        press(likes)
        assertEquals(listOf("library://track/7"), liked.toList())
        press(likes)
        assertEquals(emptyList(), liked.toList())
        assertEquals(listOf(true), lookups.toList(), "the services are never searched")
    }

    @Test fun aSongTheLibraryLacksIsSearchedForWhenLiked() = runTest {
        onService = "spotify--x://track/t1"
        val likes = playingLikes()
        assertEquals(song, likes.current.value?.song)
        assertNull(likes.current.value?.item)
        assertEquals(LikeOutcome.AddedToLibrary, press(likes))
        assertEquals(listOf("spotify--x://track/t1"), liked.toList())
        assertEquals("spotify--x://track/t1", likes.current.value?.item?.uri)
        assertEquals(listOf(true, false), lookups.toList())
    }

    @Test fun aSongNobodyHasLikesTheStation() = runTest {
        val likes = playingLikes()
        val shown = likes.current.value!!
        assertEquals(LikeOutcome.LikedStation, press(likes))
        assertEquals(PlayingLike("p", now.value!!.playingItem!!), likes.current.value)
        likes.toggle(shown)
        assertEquals(listOf(station.uri), liked.toList(), "a second press on the song never takes the station's like back")
    }

    @Test fun theNextSongIsLookedUpAnew() = runTest {
        inLibrary = "library://track/7"
        val likes = playingLikes()
        inLibrary = null
        now.value = playing(station, title = "Slow Tide")
        runCurrent()
        assertEquals("Slow Tide", likes.current.value?.song?.title)
        assertNull(likes.current.value?.item)
        assertEquals(listOf(true, true), lookups.toList())
    }

    @Test fun aStationThatNamesNoSongIsLikedItself() = runTest {
        listOf(null, "").forEach { artist ->
            now.value = playing(station, artist = artist)
            assertEquals(PlayingLike("p", now.value!!.playingItem!!), playingLikes().current.value)
        }
        assertEquals(emptyList(), lookups.toList())
    }

    @Test fun before211TheStationIsLiked() = runTest {
        val likes = playingLikes(FakeMaServer.HELLO_2_10_16)
        assertNull(likes.current.value?.song)
        press(likes)
        assertEquals(listOf(station.uri), liked.toList())
        assertEquals(emptyList(), lookups.toList())
    }
}
