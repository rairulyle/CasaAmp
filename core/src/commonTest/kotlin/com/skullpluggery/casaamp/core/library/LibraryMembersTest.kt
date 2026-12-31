package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.PlaylistAccess
import com.skullpluggery.casaamp.core.model.ProviderMapping
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryMembersTest {
    private val server = FakeMaServer()
    private val sent = mutableListOf<Pair<String, JsonObject?>>()
    private var stored: String? = null

    private fun mapping(member: Boolean?) = ProviderMapping("a1", "spotify", "spotify--x", inLibrary = member)
    private val kept = MediaItem("7", "library", uri = "library://album/7", mediaType = MediaType.ALBUM, providerMappings = listOf(mapping(true)))
    private val ofService = MediaItem("a1", "spotify--x", uri = "spotify--x://album/a1", mediaType = MediaType.ALBUM, providerMappings = listOf(mapping(false)))

    private fun row(member: Boolean) =
        """{"item_id":"7","provider":"library","uri":"library://album/7","media_type":"album","provider_mappings":[{"item_id":"a1","provider_instance":"spotify--x","in_library":$member}]}"""

    private suspend fun TestScope.members(): LibraryMembers {
        server.on("music/get_library_item") { Reply.Ok(stored?.let(maJson::parseToJsonElement)) }
        server.on("music/library/add_item") { args ->
            sent += "add" to args
            stored = row(true)
            Reply.Ok(maJson.parseToJsonElement(row(true)))
        }
        server.on("music/library/remove_item") { args ->
            sent += "remove" to args
            stored = null
            Reply.Ok(null)
        }
        val signedIn = signedIn(server)
        return LibraryMembers(signedIn.client, signedIn.session, backgroundScope).also { runCurrent() }
    }

    @Test fun anItemSaysItselfWhetherItIsInTheLibrary() {
        val known = KnownMembers()
        assertEquals(true, known.isInLibrary(kept))
        assertEquals(false, known.isInLibrary(ofService))
        assertEquals(false, known.isInLibrary(kept.copy(providerMappings = listOf(mapping(false)))), "a row that only goes with something saved")
        assertEquals(true, known.isInLibrary(kept.copy(providerMappings = emptyList(), favorite = true)))
    }

    @Test fun whatTheLibraryCannotHoldHasNoAnswer() {
        val known = KnownMembers()
        listOf(MediaType.PODCAST_EPISODE, MediaType.GENRE, MediaType.FOLDER).forEach { assertNull(known.isInLibrary(kept.copy(mediaType = it))) }
        assertNull(known.isInLibrary(kept.copy(provider = "external")))
    }

    @Test fun whatTheServerSaysStandsOverAnOldList() = runTest {
        val members = members()
        stored = row(true)
        members.refresh(ofService)
        assertEquals(true, members.known.value.isInLibrary(ofService))
        stored = row(false)
        members.refresh(ofService)
        assertEquals(false, members.known.value.isInLibrary(ofService))
        stored = null
        members.refresh(kept)
        assertEquals(false, members.known.value.isInLibrary(kept))
    }

    @Test fun anItemGoesInByItsUriAndOutByTheLibrarysId() = runTest {
        val members = members()
        val changes = mutableListOf<LibraryChange>()
        backgroundScope.launch { members.changes.collect { changes += it } }
        runCurrent()
        members.add(ofService)
        assertEquals(true, members.known.value.isInLibrary(ofService))
        members.remove(ofService)
        runCurrent()
        assertEquals(listOf(false, false), listOf(ofService, kept).map(members.known.value::isInLibrary))
        assertEquals("add" to JsonObject(mapOf("item" to JsonPrimitive("spotify--x://album/a1"))), sent.first())
        assertEquals("remove" to JsonObject(mapOf("media_type" to JsonPrimitive("album"), "library_item_id" to JsonPrimitive("7"))), sent.last())
        assertEquals(listOf(LibraryChange.Added::class, LibraryChange.Removed::class), changes.map { it::class })
    }

    @Test fun whatLeftTheLibraryGoesBackInByItsServicesId() = runTest {
        members().add(kept)
        assertEquals(JsonPrimitive("spotify--x://album/a1"), sent.single().second?.get("item"))
    }

    @Test fun whatWasRemovedHereGoesBackAlsoFromAListThatOnlyNamesIt() = runTest {
        val members = members()
        stored = row(true)
        members.remove(kept)
        members.add(kept.copy(providerMappings = emptyList()))
        assertEquals(JsonPrimitive("spotify--x://album/a1"), sent.last().second?.get("item"))
    }

    private fun user(json: String, scopes: String = """{"user":["library.write"],"keeper":["library.manage"]}""") {
        server.on("auth/me") { Reply.Ok(maJson.parseToJsonElement(json)) }
        server.on("auth/scopes") { Reply.Ok(maJson.parseToJsonElement(scopes)) }
    }

    @Test fun anotherUsersPlaylistIsNotOfferedForRemoval() = runTest {
        fun playlist(access: PlaylistAccess?, uri: String = "library://playlist/1", editable: Boolean = true) =
            MediaItem("1", "library", uri = uri, mediaType = MediaType.PLAYLIST, isEditable = editable, access = access, providerMappings = listOf(mapping(true)))
        user("""{"user_id":"me","role":"user"}""")
        val members = members()
        val known = { members.known.value }
        assertEquals(listOf(true, true, null, null), listOf(null, PlaylistAccess("me"), PlaylistAccess("you"), PlaylistAccess("you", collaborative = true)).map { known().changeable(playlist(it), offersRemoval = true) })
        assertEquals(true, known().changeable(playlist(null, editable = false), offersRemoval = true), "a playlist followed on a service")
        assertEquals(true, known().changeable(kept, offersRemoval = true))
        assertEquals(true, known().isInLibrary(playlist(PlaylistAccess("you"))))

        stored = """{"item_id":"9","provider":"library","uri":"library://playlist/9","media_type":"playlist","favorite":true,"access":{"owner":"you"}}"""
        val summary = playlist(null, uri = "library://playlist/9")
        assertEquals(true, known().changeable(summary, offersRemoval = true))
        members.refresh(summary)
        assertNull(known().changeable(summary, offersRemoval = true))
    }

    @Test fun nothingOffersRemovalWhileThatIsSwitchedOff() {
        val inIt = MediaType.entries.flatMap { type ->
            listOf(true, false).map { MediaItem("1", "library", uri = "library://${type.name}/1", mediaType = type, isEditable = it, favorite = true, providerMappings = listOf(mapping(true))) }
        }
        inIt.forEach { assertNull(KnownMembers().changeable(it), "$it") }
        assertEquals(false, KnownMembers().changeable(MediaItem("1", "spotify", uri = "spotify://album/1", mediaType = MediaType.ALBUM)), "it can still be added")
    }

    @Test fun whoManagesTheLibraryMayRemoveEveryPlaylist() = runTest {
        val theirs = MediaItem("1", "library", uri = "library://playlist/1", mediaType = MediaType.PLAYLIST, access = PlaylistAccess("you"), providerMappings = listOf(mapping(true)))
        assertEquals(true, KnownMembers().changeable(theirs, offersRemoval = true), "the server decides while nothing is known")
        listOf("admin", "keeper").forEach { role ->
            user("""{"user_id":"me","role":"$role"}""")
            assertEquals(true, members().known.value.changeable(theirs, offersRemoval = true), role)
        }
    }

    @Test fun aRemovalSaysWhatGoesWithIt() {
        fun of(type: MediaType, domain: String = "spotify", editable: Boolean = true) =
            MediaItem("1", "library", mediaType = type, isEditable = editable, providerMappings = listOf(ProviderMapping(providerDomain = domain))).removal
        assertEquals(Removal.WITH_ALBUMS_AND_TRACKS, of(MediaType.ARTIST))
        assertEquals(Removal.WITH_TRACKS, of(MediaType.ALBUM))
        assertEquals(Removal.ITEM, of(MediaType.TRACK))
        assertEquals(Removal.ITEM, of(MediaType.PLAYLIST))
        assertEquals(Removal.DELETED, of(MediaType.PLAYLIST, "builtin"))
        assertEquals(Removal.ITEM, of(MediaType.PLAYLIST, "builtin", editable = false))
    }

    private suspend fun told(event: String, item: String?) =
        server.push("""{"event":"$event","object_id":null,"data":$item}""")

    @Test fun whatTheServerTellsIsAChangeLikeOnesOwn() = runTest {
        val members = members()
        val changes = mutableListOf<LibraryChange>()
        backgroundScope.launch { members.changes.collect { changes += it } }
        runCurrent()
        told("media_item_added", row(true)); runCurrent()
        assertEquals(true, members.known.value.isInLibrary(ofService), "a list of the service's items that is older")
        told("media_item_updated", row(false)); runCurrent()
        assertEquals(false, members.known.value.isInLibrary(ofService))
        told("media_item_updated", row(true)); runCurrent()
        told("media_item_deleted", row(true)); runCurrent()
        assertEquals(listOf(false, false), listOf(ofService, kept).map(members.known.value::isInLibrary))
        val stored = kept.copy(providerMappings = listOf(ProviderMapping("a1", providerInstance = "spotify--x", inLibrary = true)))
        val unstored = stored.copy(providerMappings = stored.providerMappings.map { it.copy(inLibrary = false) })
        assertEquals(listOf(LibraryChange.Added(stored), LibraryChange.Updated(unstored), LibraryChange.Updated(stored), LibraryChange.Removed(stored)), changes)
    }

    @Test fun aWholeProviderComesAndGoesWithoutItsItems() = runTest {
        val members = members()
        val changes = mutableListOf<LibraryChange>()
        backgroundScope.launch { members.changes.collect { changes += it } }
        runCurrent()
        listOf("music_sync_completed", "providers_updated", "queue_updated").forEach { told(it, null) }
        told("media_item_deleted", "7")
        runCurrent()
        assertEquals(List<LibraryChange>(3) { LibraryChange.Unheard }, changes)
    }

    @Test fun likesPlaysAndNewEpisodesAreHeardOf() = runTest {
        val members = members()
        val changes = mutableListOf<LibraryChange>()
        backgroundScope.launch { members.changes.collect { changes += it } }
        runCurrent()
        val named = MediaItem("7", "library", uri = "library://album/7", mediaType = MediaType.ALBUM)
        told("favorite_updated", """{"uri":"library://album/7","favorite":true}""")
        told("favorite_updated", """{"uri":"library://album/7","favorite":null}""")
        told("playlog_updated", """{"uri":"library://album/7","fully_played":true,"userid":null}""")
        told("provider_event", """{"event":"recommendations_updated"}""")
        told("provider_event", """{"event":"something_else"}""")
        fun episodes(status: String) = """[{"id":"other","status":"running"},{"id":"recommendations_refresh_latest_episodes","status":"$status"}]"""
        listOf("success", "running", "running", "success", "success").forEach { told("tasks_updated", episodes(it)) }
        runCurrent()
        assertEquals(
            listOf(LibraryChange.Liked(named.copy(favorite = true)), LibraryChange.Liked(named), LibraryChange.Played(named), LibraryChange.Recommended, LibraryChange.Unheard),
            changes,
        )
    }
}
