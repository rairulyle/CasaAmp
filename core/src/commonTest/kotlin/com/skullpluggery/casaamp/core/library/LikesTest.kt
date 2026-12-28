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
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LikesTest {
    private val server = FakeMaServer()
    private val sent = mutableListOf<Pair<String, JsonObject?>>()

    /* The library's item 7, which stands for the service's t1, and what the user thinks of it. */
    private var isStored = true
    private var stored: Boolean? = false
    private var mappings = "[]"

    private val inLibrary = MediaItem("7", "library", uri = "library://track/7", mediaType = MediaType.TRACK)
    private val ofService = MediaItem("t1", "spotify--x", uri = "spotify--x://track/t1", mediaType = MediaType.TRACK)

    private fun json(favorite: Boolean?) =
        """{"item_id":"7","provider":"library","name":"Seven","uri":"library://track/7","media_type":"track","favorite":$favorite,"provider_mappings":$mappings}"""

    private suspend fun TestScope.likes(hello: String = FakeMaServer.HELLO_2_11_1): Pair<Likes, SignedIn> {
        server.helloJson = hello
        server.on("music/get_library_item") { Reply.Ok(if (isStored) maJson.parseToJsonElement(json(stored)) else null) }
        fun change(command: String, favorite: (JsonObject) -> Boolean?) = server.on(command) { args ->
            sent += command to args
            stored = favorite(args!!)
            isStored = true
            Reply.Ok(null)
        }
        change("music/favorites/set_item") { it["favorite"]?.jsonPrimitive?.booleanOrNull }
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
        assertEquals(LikeOutcome.Done, likes.toggle(inLibrary))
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
        isStored = false
        val likes = likes().first
        assertEquals(LikeOutcome.AddedToLibrary, likes.toggle(ofService))
        assertTrue(likes.known.value.isLiked(ofService))
        assertTrue(likes.known.value.isLiked(inLibrary), "the library's own item is the same one")
    }

    private fun mappedTo(domain: String) = """[{"item_id":"x","provider_domain":"$domain","provider_instance":"$domain--1"}]"""

    @Test fun before211ALikeIsNotTakenBackWhereThatIsADislike() = runTest {
        stored = true
        val likes = likes(FakeMaServer.HELLO_2_10_16).first
        mapOf("apple_music" to "Apple Music", "plex" to "Plex").forEach { (domain, name) ->
            mappings = mappedTo(domain)
            assertEquals(LikeOutcome.WouldDislike(name), likes.toggle(inLibrary.copy(favorite = true)))
            assertTrue(likes.known.value.isLiked(inLibrary))
        }
        assertEquals(emptyList(), sent.toList())
        mappings = mappedTo("opensubsonic")
        likes.toggle(inLibrary)
        assertEquals(listOf("music/favorites/remove_item"), sent.map { it.first })
    }

    @Test fun from211EveryLikeCanBeTakenBack() = runTest {
        stored = true
        mappings = mappedTo("apple_music")
        val likes = likes().first
        assertEquals(LikeOutcome.Done, likes.toggle(inLibrary.copy(favorite = true)))
        assertEquals(listOf<Any?>(JsonNull), sent.map { (_, args) -> args?.get("favorite") })
    }

    @Test fun whatIsNotLikedIsNeverTakenBack() = runTest {
        listOf(FakeMaServer.HELLO_2_10_16, FakeMaServer.HELLO_2_11_1).forEach { hello ->
            stored = false
            val likes = likes(hello).first
            likes.toggle(inLibrary.copy(favorite = true))
            assertFalse(likes.known.value.isLiked(inLibrary.copy(favorite = true)), "the old heart goes")
        }
        assertEquals(emptyList(), sent.toList())
    }

    @Test fun pressesOnOneItemFollowEachOtherAndTheLastOneCounts() = runTest {
        isStored = false
        val likes = likes().first
        server.on("music/favorites/set_item") { args ->
            sent += "music/favorites/set_item" to args
            Reply.Silent
        }
        val presses = (1..2).map { backgroundScope.launch { likes.toggle(ofService) } }
        runCurrent()
        assertEquals(1, sent.size, "the second waits for the first")
        isStored = true
        stored = true
        server.on("music/favorites/set_item") { args ->
            sent += "music/favorites/set_item" to args
            stored = false
            Reply.Ok(null)
        }
        answerPending()
        assertTrue(presses.all { it.isCompleted })
        assertEquals(listOf(JsonPrimitive(true), JsonNull), sent.map { (_, args) -> args?.get("favorite") })
        assertFalse(likes.known.value.isLiked(ofService))
    }

    @Test fun threeQuickPressesAreOneLike() = runTest {
        val likes = likes().first
        server.on("music/favorites/set_item") { args ->
            sent += "music/favorites/set_item" to args
            Reply.Silent
        }
        repeat(3) { backgroundScope.launch { likes.toggle(inLibrary) } }
        runCurrent()
        stored = true
        answerPending()
        assertEquals(listOf<Any?>(JsonPrimitive(true)), sent.map { (_, args) -> args?.get("favorite") })
        assertTrue(likes.known.value.isLiked(inLibrary))
    }

    private suspend fun TestScope.answerPending() {
        val id = server.received.last { it["command"] == JsonPrimitive("music/favorites/set_item") }.getValue("message_id").jsonPrimitive.content
        server.push("""{"message_id":"$id","result":null}""")
        runCurrent()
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
        assertTrue(likes.known.value.isDisliked(ofService))
        event("favorite_updated", """{"uri":"library://track/7","favorite":null}""")
        assertFalse(likes.known.value.isDisliked(inLibrary.copy(favorite = false)))
    }

    private fun sentFavorites() = sent.map { (_, args) -> args?.get("favorite") }

    @Test fun aDislikeIsSetAndTakenBack() = runTest {
        isStored = false
        val likes = likes().first
        assertTrue(likes.known.value.canDislike)
        assertEquals(LikeOutcome.Done, likes.toggleDislike(ofService), "it does not join the library")
        assertTrue(likes.known.value.isDisliked(ofService))
        likes.toggleDislike(ofService)
        assertFalse(likes.known.value.isDisliked(ofService))
        assertEquals(listOf<Any?>(JsonPrimitive(false), JsonNull), sentFavorites())
    }

    @Test fun aLikeTakesThePlaceOfADislikeAndTheOtherWayRound() = runTest {
        val likes = likes().first
        likes.toggle(inLibrary.copy(favorite = false))
        assertTrue(likes.known.value.isLiked(inLibrary))
        likes.toggleDislike(inLibrary)
        assertTrue(likes.known.value.isDisliked(inLibrary))
        assertFalse(likes.known.value.isLiked(inLibrary))
        assertEquals(listOf<Any?>(JsonPrimitive(true), JsonPrimitive(false)), sentFavorites())
    }

    @Test fun before211NotLikedIsNoDislike() = runTest {
        val likes = likes(FakeMaServer.HELLO_2_10_16).first
        likes.refresh(inLibrary)
        assertFalse(likes.known.value.canDislike)
        assertFalse(likes.known.value.isDisliked(inLibrary.copy(favorite = false)))
    }

    @Test fun before211TheChangedItemTells() = runTest {
        val likes = likes(FakeMaServer.HELLO_2_10_16).first
        event("media_item_updated", json(true))
        assertTrue(likes.known.value.isLiked(inLibrary))
        event("media_item_updated", json(false))
        assertFalse(likes.known.value.isLiked(inLibrary.copy(favorite = true)))
    }

    private fun lookups() = server.received.count { it["command"] == JsonPrimitive("music/get_library_item") }

    private suspend fun TestScope.reconnect() {
        server.drop()
        advanceTimeBy(1_001)
        runCurrent()
    }

    @Test fun aLikeStaysOnANewConnection() = runTest {
        val likes = likes().first
        likes.toggle(inLibrary)
        likes.refresh(ofService)
        reconnect()
        assertTrue(likes.known.value.isLiked(inLibrary), "a list read before does not know of it")
        assertTrue(likes.known.value.isLiked(ofService))
    }

    @Test fun aNewConnectionReadsAgainWhatMayHaveChangedMeanwhile() = runTest {
        val likes = likes().first
        likes.toggle(inLibrary)
        likes.refresh(ofService)
        stored = null
        reconnect()
        assertFalse(likes.known.value.isLiked(inLibrary.copy(favorite = true)))
        assertFalse(likes.known.value.isLiked(ofService))
        sent.clear()
        likes.toggle(inLibrary)
        assertEquals(JsonPrimitive(true), sent.single().second?.get("favorite"))
    }

    @Test fun aLikeThatCannotBeReadAgainStays() = runTest {
        val likes = likes().first
        likes.toggle(inLibrary)
        server.on("music/get_library_item") { Reply.Fail(999, "busy") }
        reconnect()
        assertTrue(likes.known.value.isLiked(inLibrary))
    }

    @Test fun aNewConnectionReadsOnlyTheLatestAgain() = runTest {
        val likes = likes().first
        server.on("music/get_library_item") { Reply.Fail(999, "busy") }
        val many = List(150) { MediaItem("$it", "library", uri = "library://track/$it", mediaType = MediaType.TRACK) }
        many.forEach { event("favorite_updated", """{"uri":"${it.uri}","favorite":true}""") }
        listOf(null, true).forEach { event("favorite_updated", """{"uri":"${many.first().uri}","favorite":$it}""") }
        val before = lookups()
        reconnect()
        assertEquals(100, lookups() - before)
        assertEquals(listOf(many.first()) + many.takeLast(99), many.filter(likes.known.value::isLiked))
    }

    @Test fun anItemTheLibraryNoLongerHasIsNotLiked() = runTest {
        isStored = false
        val likes = likes().first
        likes.refresh(inLibrary)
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
