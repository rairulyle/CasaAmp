package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.SignedIn
import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LikesTest {
    private val server = FakeMaServer()
    private val sent = mutableListOf<Pair<String, JsonObject?>>()

    /* The library's item 7, which stands for the service's t1; null while it is not in the library. */
    private var stored: Boolean? = false

    private val inLibrary = MediaItem("7", "library", uri = "library://track/7", mediaType = MediaType.TRACK)
    private val ofService = MediaItem("t1", "spotify--x", uri = "spotify--x://track/t1", mediaType = MediaType.TRACK)

    private fun json(favorite: Boolean?) =
        """{"item_id":"7","provider":"library","name":"Seven","uri":"library://track/7","media_type":"track","favorite":$favorite}"""

    private suspend fun TestScope.likes(hello: String = FakeMaServer.HELLO_2_11_1): Pair<Likes, SignedIn> {
        server.helloJson = hello
        server.on("music/get_library_item") { Reply.Ok(stored?.let { maJson.parseToJsonElement(json(it)) }) }
        fun change(command: String, favorite: (JsonObject) -> Boolean) = server.on(command) { args ->
            sent += command to args
            stored = favorite(args!!)
            Reply.Ok(null)
        }
        change("music/favorites/set_item") { it["favorite"] == JsonPrimitive(true) }
        change("music/favorites/add_item") { true }
        change("music/favorites/remove_item") { false }
        val signedIn = signedIn(server)
        val likes = Likes(signedIn.client, signedIn.session, backgroundScope)
        runCurrent()
        return likes to signedIn
    }

    private suspend fun TestScope.event(name: String, data: String) {
        server.push("""{"event":"$name","object_id":"library://track/7","data":$data}""")
        runCurrent()
    }

    @Test fun from211ALikeIsSetAndClearedByUri() = runTest {
        val likes = likes().first
        assertFalse(likes.toggle(inLibrary))
        assertTrue(likes.known.value.isLiked(inLibrary))
        likes.toggle(inLibrary)
        assertFalse(likes.known.value.isLiked(inLibrary))
        assertEquals(listOf(JsonPrimitive(true), JsonNull), sent.map { (_, args) -> args?.get("favorite") })
        assertTrue(sent.all { (command, args) -> command == "music/favorites/set_item" && args?.get("item") == JsonPrimitive("library://track/7") })
    }

    @Test fun before211TakingALikeBackNeedsTheLibrarysId() = runTest {
        val likes = likes(FakeMaServer.HELLO_2_10_16).first
        likes.toggle(ofService)
        likes.toggle(ofService)
        assertEquals(listOf("music/favorites/add_item", "music/favorites/remove_item"), sent.map { it.first })
        assertEquals(
            mapOf("media_type" to JsonPrimitive("track"), "library_item_id" to JsonPrimitive("7")),
            sent.last().second?.toMap(),
        )
        assertFalse(likes.known.value.isLiked(ofService))
    }

    @Test fun aLikeSaysWhenItPutTheItemInTheLibrary() = runTest {
        stored = null
        val likes = likes().first
        assertTrue(likes.toggle(ofService))
        assertTrue(likes.known.value.isLiked(ofService))
        assertTrue(likes.known.value.isLiked(inLibrary), "the library's own item is the same one")
    }

    @Test fun aRefusedLikeChangesNothing() = runTest {
        val likes = likes().first
        server.on("music/favorites/set_item") { Reply.Fail(22, "This command requires another scope") }
        assertEquals(22, assertFailsWith<MaException> { likes.toggle(inLibrary) }.errorCode)
        assertFalse(likes.known.value.isLiked(inLibrary))
    }

    @Test fun likesMadeElsewhereArriveAsEvents() = runTest {
        val likes = likes().first
        likes.refresh(ofService)
        event("favorite_updated", """{"uri":"library://track/7","media_type":"track","item_id":"7","favorite":true,"user_id":"u"}""")
        assertTrue(likes.known.value.isLiked(ofService))
        event("media_item_updated", json(null))
        assertTrue(likes.known.value.isLiked(inLibrary), "from 2.11 a changed item says nothing about likes")
        event("favorite_updated", """{"uri":"library://track/7","favorite":false}""")
        assertFalse(likes.known.value.isLiked(inLibrary), "a dislike is not a like")
    }

    @Test fun before211TheChangedItemTells() = runTest {
        val likes = likes(FakeMaServer.HELLO_2_10_16).first
        event("media_item_updated", json(true))
        assertTrue(likes.known.value.isLiked(inLibrary))
        event("media_item_updated", json(false))
        assertFalse(likes.known.value.isLiked(inLibrary.copy(favorite = true)))
    }

    @Test fun whatOneAccountLikesIsForgottenWithIt() = runTest {
        val (likes, signedIn) = likes()
        likes.toggle(inLibrary)
        signedIn.session.signOut()
        runCurrent()
        assertFalse(likes.known.value.isLiked(inLibrary))
    }
}
