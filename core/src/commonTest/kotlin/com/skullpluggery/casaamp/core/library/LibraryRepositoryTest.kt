package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.Fixtures
import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NoReplyException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.ProviderMapping
import com.skullpluggery.casaamp.core.providers.PlaylistMaker
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.providers.ProviderSource
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class CountingDispatcher(private val inner: CoroutineDispatcher) : CoroutineDispatcher() {
    var dispatches = 0

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        dispatches++
        inner.dispatch(context, block)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryRepositoryTest {
    private val server = FakeMaServer()
    private val sent = mutableListOf<Pair<String, JsonObject?>>()
    private var decoding: CountingDispatcher? = null

    private fun reply(command: String, json: String) = answer(command) { Reply.Ok(maJson.parseToJsonElement(json)) }

    private fun answer(command: String, reply: () -> Reply) = server.on(command) { args ->
        sent += command to args
        reply()
    }

    private suspend fun TestScope.repository(): LibraryRepository {
        val signedIn = signedIn(server)
        runCurrent()
        val dispatcher = CountingDispatcher(StandardTestDispatcher(testScheduler))
        decoding = dispatcher
        return LibraryRepository(signedIn.client, dispatcher)
    }

    private fun args(build: JsonObjectBuilder.() -> Unit) = buildJsonObject(build)

    private fun array(vararg json: String) = maJson.parseToJsonElement(json.joinToString(",", "[", "]")).jsonArray

    @Test fun homeRowsLeaveOutRowsThatAreOffByDefault() = runTest {
        reply("music/recommendations", Fixtures.RECOMMENDATIONS)
        val rows = repository().homeRowsReader()()
        assertEquals(
            listOf(
                HomeRow("recently_played", "recommendations", "Recently played", null),
                HomeRow("made_for_you", "spotify--abc", "Made for you", "Mixes picked for you"),
            ),
            rows,
        )
        assertEquals(listOf("music/recommendations" to null), sent.toList())
    }

    private suspend fun TestScope.homeIds(discoverRows: String): List<String> {
        reply("music/recommendations", Fixtures.RECOMMENDATIONS)
        reply("auth/me", """{"user_id":"u","username":"dev","preferences":{"theme":"dark","discover.rows":$discoverRows}}""")
        return repository().homeRowsReader()().map { it.itemId }
    }

    @Test fun homeRowsFollowTheUsersDiscoverLayout() = runTest {
        val rows = homeIds(
            """{"hidden":["recommendations://recently_played"],"shown":["recommendations://forgotten_albums"],""" +
                """"order":["top_picks","spotify--abc://made_for_you","recommendations://forgotten_albums"]}""",
        )
        assertEquals(listOf("made_for_you", "forgotten_albums"), rows)
        assertEquals(listOf("auth/me", "music/recommendations"), sent.map { it.first }.sorted())
    }

    @Test fun aLayoutThatCannotBeReadAgainStands() = runTest {
        reply("music/recommendations", Fixtures.RECOMMENDATIONS)
        reply("auth/me", """{"preferences":{"discover.rows":{"hidden":["recommendations://recently_played"]}}}""")
        val repository = repository()
        val read = repository.homeRowsReader()
        assertEquals(listOf("made_for_you"), read().map { it.itemId })
        answer("auth/me") { Reply.Fail(999, "busy") }
        assertEquals(listOf("made_for_you"), read().map { it.itemId })
        assertEquals(2, repository.homeRowsReader()().size, "another user's layout is not this one's")
    }

    @Test fun theLayoutOfAnOlderWebAppCounts() = runTest {
        reply("music/recommendations", Fixtures.RECOMMENDATIONS)
        reply(
            "auth/me",
            """{"preferences":{"discoverRowSettings":{"recommendations://recently_played":{"position":4,"enabled":true},""" +
                """"spotify--abc://made_for_you":{"position":1,"enabled":true},"recommendations://gone":{"position":0,"enabled":false},"bad":7}}}""",
        )
        assertEquals(listOf("made_for_you", "recently_played"), repository().homeRowsReader()().map { it.itemId })
    }

    @Test fun anUnreadableDiscoverLayoutLeavesHomeAsItIs() = runTest {
        assertEquals(listOf("recently_played", "made_for_you"), homeIds("""{"hidden":"all","order":[{}]}"""))
    }

    private fun artistJson(id: String, provider: String = "library") =
        """{"item_id":"$id","provider":"$provider","name":"$id","uri":"$provider://artist/$id","media_type":"artist"}"""

    @Test fun similarArtistsLeaveOutTheArtistItselfAndThoseWithoutAPage() = runTest {
        reply("music/artists/similar_artists", "[${artistJson("5")},${artistJson("6")},${artistJson("6")},${artistJson("mb", "external")}]")
        assertEquals(listOf("6"), repository().similarArtists("5", "library").map { it.itemId })
        assertEquals(
            listOf("music/artists/similar_artists" to args { put("item_id", "5"); put("provider_instance_id_or_domain", "library"); put("limit", 20) }),
            sent.toList(),
        )
    }

    @Test fun appearsOnIsAskedOfNewServersForLibraryArtistsOnly() = runTest {
        reply("music/artists/artist_appears_on", "[${Fixtures.ALBUM_SUMMARY}]")
        assertEquals(emptyList(), repository().appearsOn("5", "library"))
        assertEquals(emptyList(), sent.toList())
    }

    @Test fun appearsOnFrom211() = runTest {
        server.helloJson = FakeMaServer.HELLO_2_11_1
        reply("music/artists/artist_appears_on", "[${Fixtures.ALBUM_SUMMARY}]")
        val repository = repository()
        assertEquals(emptyList(), repository.appearsOn("5", "spotify--x"))
        assertEquals(listOf("21"), repository.appearsOn("5", "library").map { it.itemId })
        assertEquals(
            listOf("music/artists/artist_appears_on" to args { put("item_id", "5"); put("provider_instance_id_or_domain", "library"); put("limit", 50) }),
            sent.toList(),
        )
    }

    @Test fun rowItemsSendsProviderAndItemIdAndDropsFolders() = runTest {
        reply(
            "music/recommendations/items",
            "[${Fixtures.ALBUM_SUMMARY},${Fixtures.FOLDER_ITEM},${Fixtures.TRACK_WITHOUT_ALBUM}]",
        )
        val row = HomeRow("made_for_you", "spotify--abc", "Made for you", null)
        val items = repository().rowItems(row).items
        assertEquals(listOf("21", "31"), items.map { it.itemId })
        assertEquals(
            listOf("music/recommendations/items" to args { put("provider", "spotify--abc"); put("item_id", "made_for_you") }),
            sent.toList(),
        )
    }

    @Test fun rowItemsKeepsOnlyKindsTheAppHandles() = runTest {
        fun item(id: String, type: String) = """{"item_id":"$id","provider":"library","name":"$id","uri":"library://$type/$id","media_type":"$type"}"""
        val kinds = listOf("artist", "album", "playlist", "track", "radio", "podcast", "audiobook", "podcast_episode", "genre", "folder", "unknown")
        reply("music/recommendations/items", kinds.joinToString(",", "[", "]") { item(it, it) })
        val row = HomeRow("recently_played", "recommendations", "Recently played", null)
        assertEquals(kinds.take(8), repository().rowItems(row).items.map { it.itemId })
    }

    private fun albums(ids: IntRange) = ids.map { """{"item_id":"$it","provider":"library","name":"$it","uri":"library://album/$it","media_type":"album"}""" }

    @Test fun onlyTheServersOwnRowsAreCut() = runTest {
        server.helloJson = FakeMaServer.HELLO_2_11_1
        val repository = repository()
        suspend fun hasMore(provider: String, count: Int): Boolean {
            reply("music/recommendations/items", albums(1..count).joinToString(",", "[", "]"))
            return repository.rowItems(HomeRow("row", provider, "Row", null)).hasMore
        }
        assertEquals(true, hasMore("recommendations", 10))
        assertEquals(false, hasMore("recommendations", 9))
        assertEquals(false, hasMore("spotify--abc", 10))
    }

    @Test fun anOlderServerListsNoFullRow() = runTest {
        reply("music/recommendations/items", albums(1..10).joinToString(",", "[", "]"))
        assertEquals(false, repository().rowItems(HomeRow("row", "recommendations", "Row", null)).hasMore)
    }

    private val back = """{"item_id":"back","provider":"discover","name":"..","path":"discover://recommendations","media_type":"folder"}"""

    @Test fun aFullRowIsBrowsedPageByPageWithoutTheWayBackUp() = runTest {
        reply("music/browse", (listOf(back) + albums(1..3)).joinToString(",", "[", "]"))
        val page = repository().fullRow(HomeRow("recently_added_albums", "recommendations", "Recently added albums", null), 0, 96)
        assertEquals(listOf("1", "2", "3"), page.items.map { it.itemId })
        assertEquals(4, page.rawSize)
        assertEquals(
            listOf("music/browse" to args { put("path", "discover://recommendations/recently_added_albums"); put("limit", 96); put("offset", 0) }),
            sent.toList(),
        )
    }

    @Test fun aFullRowTheServerCouldNotReadFails() = runTest {
        reply("music/browse", "[$back]")
        val repository = repository()
        val row = HomeRow("recently_played", "recommendations", "Recently played", null)
        assertFailsWith<MaException> { repository.fullRow(row, 0, 96) }
        assertEquals(emptyList(), repository.fullRow(row, 96, 96).items)
    }

    private fun folder(provider: String, id: String, path: String, name: String = id, playable: Boolean = false) =
        """{"item_id":"$id","provider":"$provider","name":"$name","uri":"$provider://folder/$id","media_type":"folder","path":"$path","is_playable":$playable}"""

    @Test fun browsingStartsWithTheProvidersThatHaveFolders() = runTest {
        reply(
            "music/browse",
            listOf(
                folder("filesystem_local", "root", "filesystem_local--x://", "My Music"),
                folder("airplay", "root", "airplay--x://", "AirPlay in"),
                folder("live_sources", "root", "live_sources://", "Live sources"),
                """{"item_id":"in","provider":"line--x","name":"Line in","uri":"line--x://audio_source/in","media_type":"audio_source"}""",
            ).joinToString(",", "[", "]"),
        )
        val root = repository().browseRoot(ProviderNames(emptyMap(), emptyMap(), withoutFolders = setOf("airplay--x")))
        assertEquals(listOf("My Music"), root.map { it.name })
        assertEquals("filesystem_local--x://", root.single().path)
    }

    private val parent = folder("spotify--x", "back", "spotify--x://", "..")

    @Test fun aFolderIsPlayedByItsWholePathAtItsOwnAccount() = runTest {
        reply("music/browse", "[$parent,${folder("spotify", "mix", "spotify--x://recommendations/mix", "", playable = true)}]")
        val folder = repository().folderPages("spotify--x://recommendations")(0, 96).items.single()
        assertEquals("spotify--x://folder/recommendations/mix", folder.uri)
        assertEquals("mix", folder.name)
        assertTrue(folder.isPlayable)
    }

    @Test fun anOlderServerIsAskedOnceForAWholeFolder() = runTest {
        reply("music/browse", (listOf(parent) + albums(1..5)).joinToString(",", "[", "]"))
        val pages = PagedList(2, MediaItem::uri, fetch = repository().folderPages("spotify--x://albums"))
        repeat(4) { pages.loadMore() }
        assertEquals((1..5).map { "$it" }, pages.state.value.items.map { it.itemId })
        assertTrue(pages.state.value.endReached)
        assertEquals(listOf("music/browse" to args { put("path", "spotify--x://albums") }), sent.toList())
    }

    @Test fun aNewerServerIsAskedForEachPageAndCountsTheWayBackUp() = runTest {
        server.helloJson = FakeMaServer.HELLO_2_11_1
        val all = array(parent, *albums(1..4).toTypedArray())
        server.on("music/browse") { args ->
            sent += "music/browse" to args
            Reply.Ok(JsonArray(all.drop(args!!.getValue("offset").jsonPrimitive.int).take(args.getValue("limit").jsonPrimitive.int)))
        }
        val pages = PagedList(3, MediaItem::uri, fetch = repository().folderPages("spotify--x://albums"))
        repeat(2) { pages.loadMore() }
        assertEquals((1..4).map { "$it" }, pages.state.value.items.map { it.itemId })
        assertTrue(pages.state.value.endReached)
        assertEquals(listOf(0, 3), sent.map { it.second!!.getValue("offset").jsonPrimitive.int })
    }

    @Test fun listRepliesHaveNoDuplicateUris() = runTest {
        val twice = "[${Fixtures.ALBUM_SUMMARY},${Fixtures.TRACK_WITHOUT_ALBUM},${Fixtures.ALBUM_SUMMARY}]"
        reply("music/recommendations/items", twice)
        reply("music/albums/library_items", twice)
        reply("music/artists/artist_albums", twice)
        reply("music/albums/album_tracks", twice)
        reply("music/search", """{"albums":$twice,"tracks":$twice}""")
        val repository = repository()
        val row = HomeRow("recently_played", "recommendations", "Recently played", null)
        val search = repository.search("mid")
        val keyedByUri = listOf(
            repository.rowItems(row).items,
            repository.library(LibraryKind.ALBUMS, 0, 100).items,
            repository.artistAlbums("5", "library"),
            search.albums,
            search.tracks,
        )
        keyedByUri.forEach { assertEquals(listOf("21", "31"), it.map { item -> item.itemId }) }
        assertEquals(3, repository.library(LibraryKind.ALBUMS, 0, 100).rawSize)
        assertEquals(listOf("21", "31", "21"), repository.albumTracks("21", "library").map { it.itemId })
    }

    @Test fun librarySendsPagingAndOrder() = runTest {
        val replies = mapOf(
            LibraryKind.ARTISTS to Fixtures.ARTIST_SUMMARY,
            LibraryKind.ALBUMS to Fixtures.ALBUM_SUMMARY,
            LibraryKind.PLAYLISTS to Fixtures.PLAYLIST_SUMMARY,
            LibraryKind.TRACKS to Fixtures.TRACK_WITHOUT_ALBUM,
            LibraryKind.RADIO to Fixtures.RADIO_SUMMARY,
            LibraryKind.GENRES to """{"item_id":"4","provider":"library","name":"Folk","uri":"library://genre/4","media_type":"genre"}""",
            LibraryKind.AUDIOBOOKS to book("Kettles"),
            LibraryKind.PODCASTS to book("The Kettle Hour", "podcast"),
        )
        replies.forEach { (kind, json) -> reply("music/${kind.path}/library_items", "[$json]") }
        val repository = repository()
        val names = LibraryKind.entries.map { repository.library(it, offset = 200, limit = 100).items.single().name }
        assertEquals(listOf("The Lanterns", "Midnight Avenue", "Late Drives", "Loose Single", "Night Radio", "Folk", "Kettles", "The Kettle Hour"), names)

        fun paging(extra: JsonObjectBuilder.() -> Unit = {}) = args {
            put("limit", 100)
            put("offset", 200)
            put("order_by", "sort_name")
            extra()
        }
        assertEquals(
            listOf(
                "music/artists/library_items" to paging { put("album_artists_only", true) },
                "music/albums/library_items" to paging(),
                "music/playlists/library_items" to paging(),
                "music/tracks/library_items" to paging(),
                "music/radios/library_items" to paging(),
                "music/genres/library_items" to paging { put("hide_empty", true); put("content_type", "music") },
                "music/audiobooks/library_items" to paging(),
                "music/podcasts/library_items" to paging(),
            ),
            sent.toList(),
        )
    }

    @Test fun libraryAsksForTheChosenOrder() = runTest {
        reply("music/tracks/library_items", "[]")
        repository().library(LibraryKind.TRACKS, 0, 100, SortOrder.ARTIST)
        assertEquals("track_artist_name", sent.single().second?.get("order_by")?.jsonPrimitive?.content)
    }

    @Test fun aRandomListIsAskedForWithItsSeed() = runTest {
        reply("music/albums/library_items", "[]")
        repository().library(LibraryKind.ALBUMS, 96, 96, SortOrder.RANDOM, seed = 42)
        assertEquals(
            listOf("music/albums/library_items" to args { put("limit", 96); put("offset", 96); put("order_by", "random"); put("random_seed", 42) }),
            sent.toList(),
        )
    }

    @Test fun theLetterIndexIsAskedForTheListThatShows() = runTest {
        server.helloJson = FakeMaServer.HELLO_2_11_1
        LibraryKind.entries.forEach { reply("music/${it.path}/letter_index", """[{"letter":"#","offset":0},{"letter":"A","offset":4}]""") }
        val repository = repository()
        assertEquals(listOf(LetterStart("#", 0), LetterStart("A", 4)), repository.letterIndex(LibraryKind.ARTISTS, SortOrder.NAME_Z_TO_A))
        repository.letterIndex(LibraryKind.TRACKS, SortOrder.NAME_A_TO_Z)
        listOf(LibraryKind.PLAYLISTS, LibraryKind.RADIO).forEach { assertEquals(emptyList(), repository.letterIndex(it, SortOrder.NAME_A_TO_Z)) }
        assertEquals(emptyList(), repository.letterIndex(LibraryKind.ALBUMS, SortOrder.ARTIST))
        assertEquals(
            listOf(
                "music/artists/letter_index" to args { put("sort_field", "sort_name"); put("sort_direction", "desc"); put("album_artists_only", true) },
                "music/tracks/letter_index" to args { put("sort_field", "sort_name"); put("sort_direction", "asc") },
            ),
            sent.toList(),
        )
    }

    @Test fun anOldServerIsNotAskedForLetters() = runTest {
        reply("music/albums/letter_index", """[{"letter":"A","offset":0}]""")
        assertEquals(emptyList(), repository().letterIndex(LibraryKind.ALBUMS, SortOrder.NAME_A_TO_Z))
        assertEquals(emptyList(), sent.toList())
    }

    @Test fun likedArtistsNeedNoAlbum() = runTest {
        reply("music/artists/library_items", "[]")
        repository().library(LibraryKind.ARTISTS, 0, 96, likedOnly = true)
        assertEquals(
            listOf("music/artists/library_items" to args { put("limit", 96); put("offset", 0); put("order_by", "sort_name"); put("favorite", true) }),
            sent.toList(),
        )
    }

    @Test fun aSourceAsksForAllItsAccounts() = runTest {
        reply("music/tracks/library_items", "[]")
        repository().library(LibraryKind.TRACKS, 0, 96, source = SourceOption("tidal", provider = null, instances = listOf("tidal--1", "tidal--2")))
        assertEquals("""["tidal--1","tidal--2"]""", sent.single().second?.get("provider").toString())
    }

    @Test fun onlySourcesWithItemsInTheLibraryAreOffered() = runTest {
        server.on("music/albums/library_items") { args ->
            sent += "music/albums/library_items" to args
            when (args?.get("provider").toString()) {
                """["qobuz--1"]""" -> Reply.Fail(22, "no permission")
                """["empty--1"]""" -> Reply.Ok(array())
                else -> Reply.Ok(array(Fixtures.ALBUM_SUMMARY))
            }
        }
        val instances = listOf("empty--1", "files--1", "qobuz--1", "spotify--1")
        val names = ProviderNames(instances.associateWith { it }, emptyMap(), music = instances.toSet())
        val repository = repository()
        assertEquals(listOf("files--1", "spotify--1"), repository.librarySources(LibraryKind.ALBUMS, names).map { it.key })
        sent.clear()
        assertEquals(emptyList(), repository.librarySources(LibraryKind.GENRES, names))
        assertEquals(emptyList(), repository.librarySources(LibraryKind.ALBUMS, ProviderNames(mapOf("files--1" to "Files"), emptyMap(), music = setOf("files--1"))))
        assertEquals(emptyList(), sent.toList())
    }

    private fun book(id: String, type: String = "audiobook", more: String = "") =
        """{"item_id":"$id","provider":"library","name":"$id","uri":"library://$type/$id","media_type":"$type"$more}"""

    @Test fun everyKindIsOfferedThatTheUserDidNotHideFromTheServersMenu() = runTest {
        reply("auth/me", """{"preferences":{}}""")
        val repository = repository()
        assertEquals(LibraryKind.entries, repository.offeredKinds())
        reply("auth/me", """{"preferences":{"sidebar.menu":{"hidden":["party","audiobooks","radios"],"order":["podcasts"]}}}""")
        assertEquals(LibraryKind.entries - LibraryKind.AUDIOBOOKS - LibraryKind.RADIO, repository.offeredKinds())
        reply("auth/me", """{"preferences":{"sidebar.menu":{"hidden":[${LibraryKind.entries.joinToString { "\"${it.path}\"" }}]}}}""")
        assertEquals(LibraryKind.entries, repository.offeredKinds())
        assertEquals(setOf("auth/me"), sent.map { it.first }.toSet())
        answer("auth/me") { Reply.Fail(999, "busy") }
        assertFailsWith<MaException> { repository.offeredKinds() }
    }

    @Test fun episodesComeNewestFirst() = runTest {
        reply("music/podcasts/podcast_episodes", listOf(1, 3, 2).joinToString(",", "[", "]") { book("$it", "podcast_episode", ""","position":$it""") })
        assertEquals(listOf("3", "2", "1"), repository().podcastEpisodes("7", "library").map { it.itemId })
        assertEquals(args { put("item_id", "7"); put("provider_instance_id_or_domain", "library"); put("limit", 0) }, sent.single().second)
    }

    @Test fun aPodcastIsKnownToBeEmptyUntilItHasAnEpisode() = runTest {
        val podcast = MediaItem("7", "library", mediaType = MediaType.PODCAST, totalEpisodes = 0)
        val mapped = MediaItem("x", "files--1", mediaType = MediaType.PODCAST, providerMappings = listOf(ProviderMapping("7", "library", "library")))
        reply("music/podcasts/podcast_episodes", "[]")
        val repository = repository()
        suspend fun contents(item: MediaItem) = repository.emptyItems.first().contentsOf(item)
        assertEquals(Contents.UNKNOWN, contents(podcast))
        repository.checkEmpty(podcast)
        assertEquals(Contents.NONE to Contents.NONE, contents(podcast) to contents(mapped))
        reply("music/podcasts/podcast_episodes", "[${book("e", "podcast_episode")}]")
        repository.checkEmpty(podcast)
        assertEquals(Contents.SOME, contents(podcast))
    }

    @Test fun whatOneItemHoldsSaysNothingAboutAnotherKindWithTheSameId() = runTest {
        reply("music/albums/album_tracks", "[${Fixtures.TRACK_WITHOUT_ALBUM}]")
        reply("music/playlists/playlist_tracks", "[]")
        reply("music/podcasts/podcast_episodes", "[]")
        val repository = repository()
        fun item(type: MediaType) = MediaItem("3", "library", mediaType = type)
        suspend fun contents() = listOf(MediaType.ALBUM, MediaType.PLAYLIST, MediaType.PODCAST).map { repository.emptyItems.first().contentsOf(item(it)) }
        repository.albumTracks("3", "library")
        assertEquals(listOf(Contents.SOME, Contents.SOME, Contents.UNKNOWN), contents())
        repository.playlistTracks("3", "library")
        assertEquals(listOf(Contents.SOME, Contents.NONE, Contents.UNKNOWN), contents())
        repository.checkEmpty(item(MediaType.PODCAST))
        assertEquals(listOf(Contents.SOME, Contents.NONE, Contents.NONE), contents())
    }

    @Test fun aFolderThatWasOpenedAndHeldNothingIsKnownToBeEmpty() = runTest {
        listOf(FakeMaServer.HELLO_2_10_16, FakeMaServer.HELLO_2_11_1).forEach { hello ->
            server.helloJson = hello
            val repository = repository()
            val crate = "files--x://Shelf/Crate"
            /* The server gives the folder's own id and its service's domain, which another folder can share. */
            val folder = MediaItem("Crate", "files", mediaType = MediaType.FOLDER, path = crate)
            suspend fun empty(item: MediaItem = folder) = repository.emptyItems.first().contentsOf(item) == Contents.NONE
            suspend fun open(vararg listed: String) {
                reply("music/browse", listed.joinToString(",", "[", "]"))
                repository.folderPages(crate)(0, 96)
            }
            assertFalse(empty())
            open(parent)
            assertTrue(empty())
            assertFalse(empty(folder.copy(path = "files--y://Shelf/Crate")))
            open(parent, """{"item_id":"s","provider":"files--x","name":"Rain","uri":"files--x://sound_effect/s","media_type":"sound_effect"}""")
            assertFalse(empty())
            open(folder("library", "root", "root", ".."))
            assertFalse(empty(), "the provider is gone, which says nothing about the folder")
        }
    }

    @Test fun onlyWhatMayBeEmptyIsRead() = runTest {
        reply("music/playlists/playlist_tracks", "[]")
        reply("music/playlists/add_playlist_tracks", "{}")
        val repository = repository()
        val playlist = MediaItem("2", "library", mediaType = MediaType.PLAYLIST)
        repository.checkEmpty(playlist)
        repository.checkEmpty(MediaItem("7", "library", mediaType = MediaType.PODCAST, totalEpisodes = 3))
        assertEquals(emptyList(), sent.toList())
        repository.playlistTracks("2", "library")
        assertEquals(Contents.NONE, repository.emptyItems.first().contentsOf(playlist))
        repository.checkEmpty(playlist)
        assertEquals(2, sent.size)
        repository.addToPlaylist(playlist, MediaItem("t", "library", uri = "library://track/t"))
        assertEquals(Contents.SOME, repository.emptyItems.first().contentsOf(playlist))
    }

    @Test fun searchFindsAudiobooksAndPodcasts() = runTest {
        reply("music/search", """{"audiobooks":[${book("1")}],"podcasts":[${book("2", "podcast")}]}""")
        val results = repository().search("kettle")
        assertEquals(listOf("1") to listOf("2"), results.audiobooks.map { it.itemId } to results.podcasts.map { it.itemId })
        assertEquals(false, results.isEmpty)
    }

    @Test fun onlyPlaylistsTheServerLetsEditTakeATrack() = runTest {
        fun playlist(id: String, editable: Boolean) = """{"item_id":"$id","provider":"library","name":"$id","uri":"library://playlist/$id","media_type":"playlist","is_editable":$editable}"""
        reply("music/playlists/library_items", "[${playlist("1", false)},${playlist("2", true)}]")
        reply("music/playlists/add_playlist_tracks", "{}")
        val repository = repository()
        val playlist = repository.editablePlaylists().single()
        repository.addToPlaylist(playlist, MediaItem("t1", "spotify--x", uri = "spotify--x://track/t1"))
        assertEquals("2", playlist.itemId)
        assertEquals(JsonPrimitive("last_played_desc"), sent.first().second?.get("order_by"))
        assertEquals(args { put("db_playlist_id", "2"); putJsonArray("uris") { add("spotify--x://track/t1") } }, sent.last().second)
    }

    @Test fun aNewPlaylistIsMadeWhereItWasAskedForUnderATidiedName() = runTest {
        reply("music/playlists/create_playlist", """{"item_id":"12","provider":"library","name":"Rain","uri":"library://playlist/12","media_type":"playlist","is_editable":true}""")
        val repository = repository()
        val maker = PlaylistMaker("builtin", "Music Assistant")
        assertEquals("12", repository.createPlaylist("  Rain ", maker)?.itemId)
        assertEquals(args { put("name", "Rain"); putJsonArray("media_types") { add("track") }; put("provider_instance_or_domain", "builtin") }, sent.last().second)
        sent.clear()
        assertNull(repository.createPlaylist("  ", maker))
        assertEquals(emptyList(), sent.toList())
        answer("music/playlists/create_playlist") { Reply.Fail(3, "a/b is not a valid Playlist name") }
        assertNull(repository.createPlaylist("a/b", maker))
        answer("music/playlists/create_playlist") { Reply.Fail(999, "no") }
        assertFailsWith<MaException> { repository.createPlaylist("Rain", maker) }
    }

    @Test fun aGenresShelvesKeepTheServersOrderWithoutWhatTheAppCannotShow() = runTest {
        reply(
            "music/genres/overview",
            """[{"item_id":"genre_album","name":"Albums","items":[${Fixtures.ALBUM_SUMMARY},${Fixtures.ALBUM_SUMMARY}]},""" +
                """{"item_id":"genre_sound","items":[{"item_id":"1","media_type":"sound_effect"}]},{"item_id":"genre_track","items":[${Fixtures.TRACK_WITHOUT_ALBUM}]},7]""",
        )
        val shelves = repository().genreShelves("4", "library")
        assertEquals(listOf(MediaType.ALBUM to 1, MediaType.TRACK to 1), shelves.map { it.type to it.items.size })
        assertEquals(args { put("item_id", "4"); put("provider_instance_id_or_domain", "library"); put("limit", 25) }, sent.single().second)
    }

    @Test fun anotherUsersPlaylistIsOfferedOnlyWhenItMayBeChanged() = runTest {
        fun playlist(id: String, access: String) =
            """{"item_id":"$id","provider":"library","name":"$id","uri":"library://playlist/$id","media_type":"playlist","is_editable":true,"access":$access}"""
        val all = listOf("open" to "null", "mine" to """{"owner":"me"}""", "theirs" to """{"owner":"you"}""", "shared" to """{"owner":"you","collaborative":true}""")
        reply("music/playlists/library_items", all.joinToString(",", "[", "]") { (id, access) -> playlist(id, access) })
        reply("auth/me", """{"user_id":"me","role":"user"}""")
        val repository = repository()
        assertEquals(listOf("open", "mine", "shared"), repository.editablePlaylists().map { it.itemId })
        reply("auth/me", """{"user_id":"me","role":"admin"}""")
        assertEquals(4, repository.editablePlaylists().size)
        answer("auth/me") { Reply.Fail(999, "busy") }
        assertEquals(4, repository.editablePlaylists().size)
    }

    @Test fun aServicesTrackGoesInAsTheLibrarysWhenThereIsOne() = runTest {
        reply("music/get_library_item", Fixtures.TRACK_WITHOUT_ALBUM)
        reply("music/playlists/add_playlist_tracks", "{}")
        repository().addToPlaylist(MediaItem("2", "library"), MediaItem("t1", "spotify--x", uri = "spotify--x://track/t1", mediaType = MediaType.TRACK))
        assertEquals(args { put("db_playlist_id", "2"); putJsonArray("uris") { add("library://track/31") } }, sent.last().second)
    }

    @Test fun libraryCountsItemsItCouldNotDecode() = runTest {
        reply("music/albums/library_items", """[${Fixtures.ALBUM_SUMMARY},{"name":"no id"},42]""")
        val page = repository().library(LibraryKind.ALBUMS, 0, 3)
        assertEquals(listOf("21"), page.items.map { it.itemId })
        assertEquals(3, page.rawSize)
    }

    @Test fun searchDecodesEveryGroup() = runTest {
        reply("music/search", Fixtures.SEARCH)
        val results = repository().search("lan")
        assertEquals(listOf("5"), results.artists.map { it.itemId })
        assertEquals(listOf("21"), results.albums.map { it.itemId })
        assertEquals(listOf("2", "31"), results.tracks.map { it.itemId })
        assertEquals(listOf("8"), results.playlists.map { it.itemId })
        assertEquals(listOf("3"), results.radio.map { it.itemId })
        assertFalse(results.isEmpty)
        val expected = args {
            put("search_query", "lan")
            put("limit", 10)
            putJsonArray("media_types") { listOf("artist", "album", "track", "playlist", "radio", "audiobook", "podcast").forEach(::add) }
        }
        assertEquals(listOf("music/search" to expected), sent.toList())
    }

    @Test fun aSearchOfOneServiceKeepsWhatTheLibraryHasFromIt() = runTest {
        fun album(id: String, provider: String, instance: String) =
            """{"item_id":"$id","provider":"$provider","name":"$id","uri":"$provider://album/$id","media_type":"album",""" +
                """"provider_mappings":[{"item_id":"$id","provider_domain":"${instance.substringBefore("--")}","provider_instance":"$instance"}]}"""
        val found = listOf(album("1", "library", "files--1"), album("2", "library", "tidal--2"), album("3", "tidal--1", "tidal--1"), album("4", "tidal--1", "tidal--1"))
        reply("music/search", """{"albums":${found.joinToString(",", "[", "]")}}""")
        val repository = repository()
        val tidal = SourceOption("tidal", ProviderSource("Tidal", null), listOf("tidal--1", "tidal--2"))
        assertEquals(listOf("2", "3", "4"), repository.search("lan", tidal).albums.map { it.itemId })
        assertEquals(listOf("2", "3"), repository.search("lan", tidal, limit = 2).albums.map { it.itemId })
        repository.search("lan", librarySource)
        assertEquals(listOf("""["library","tidal"]""", """["library","tidal"]""", """["library"]"""), sent.map { it.second?.get("providers").toString() })
        assertEquals(listOf("20", "4", "10"), sent.map { it.second?.get("limit").toString() })
    }

    @Test fun searchWithNoResultsIsEmpty() = runTest {
        reply("music/search", """{"artists":[],"albums":[],"tracks":[],"playlists":[],"radio":[],"genres":[]}""")
        assertTrue(repository().search("zzz", limit = 3).isEmpty)
    }

    @Test fun searchSkipsMalformedItems() = runTest {
        reply("music/search", """{"albums":[${Fixtures.ALBUM_SUMMARY},{"name":"no id"},42],"radio":"oops"}""")
        val results = repository().search("mid")
        assertEquals(listOf("21"), results.albums.map { it.itemId })
        assertEquals(emptyList(), results.radio)
        assertEquals(emptyList(), results.artists)
    }

    @Test fun itemUsesTheTypedGetter() = runTest {
        reply("music/albums/get", Fixtures.ALBUM_FULL)
        reply("music/radios/get", Fixtures.RADIO_SUMMARY)
        val repository = repository()
        assertEquals("Midnight Avenue", repository.item(MediaType.ALBUM, "21", "library").name)
        assertEquals("Night Radio", repository.item(MediaType.RADIO, "3", "library").name)
        assertEquals(
            listOf(
                "music/albums/get" to args { put("item_id", "21"); put("provider_instance_id_or_domain", "library") },
                "music/radios/get" to args { put("item_id", "3"); put("provider_instance_id_or_domain", "library") },
            ),
            sent.toList(),
        )
    }

    @Test fun itemWithNullReplyIsInvalidData() = runTest {
        reply("music/albums/get", "null")
        reply("music/tracks/get", """{"name":"no id"}""")
        val repository = repository()
        listOf(MediaType.ALBUM, MediaType.TRACK).forEach { type ->
            val error = assertFailsWith<MaException> { repository.item(type, "21", "library") }
            assertEquals(3, error.errorCode)
            assertNull(error.details)
        }
    }

    @Test fun itemOfUnsupportedTypeIsInvalidData() = runTest {
        val repository = repository()
        listOf(MediaType.FOLDER, MediaType.UNKNOWN).forEach { type ->
            val error = assertFailsWith<MaException> { repository.item(type, "21", "library") }
            assertEquals(3, error.errorCode)
            assertNull(error.details)
        }
        assertEquals(emptyList(), sent.toList())
    }

    @Test fun childListsAskForEverything() = runTest {
        val commands = listOf(
            "music/albums/album_tracks",
            "music/artists/artist_albums",
            "music/artists/artist_tracks",
            "music/artists/top_tracks",
            "music/playlists/playlist_tracks",
        )
        commands.forEach { reply(it, "[${Fixtures.TRACK_WITHOUT_ALBUM}]") }
        val repository = repository()
        val lists = listOf(
            repository.albumTracks("21", "library"),
            repository.artistAlbums("21", "library"),
            repository.artistTracks("21", "library"),
            repository.artistTopTracks("21", "library").tracks,
            repository.playlistTracks("21", "library"),
        )
        assertTrue(lists.all { list -> list.single().itemId == "31" })
        val expected = args { put("item_id", "21"); put("provider_instance_id_or_domain", "library"); put("limit", 0) }
        assertEquals(commands.map { it to expected }, sent.toList())
    }

    private fun releases(count: Int) = List(count) {
        maJson.parseToJsonElement(
            """{"item_id":"r$it","provider":"deezer--a","name":"Release $it","uri":"deezer--a://album/r$it","media_type":"album"}""",
        )
    }

    private fun serveReleases(count: Int, pageSize: Int = 100, failsAt: Int? = null) = server.on("music/artists/artist_albums") { args ->
        sent += "music/artists/artist_albums" to args
        val offset = args?.get("offset")?.jsonPrimitive?.int ?: 0
        if (offset == failsAt) Reply.Fail(999, "busy") else Reply.Ok(JsonArray(releases(count).drop(offset).take(pageSize)))
    }

    private fun offsets() = sent.map { (_, args) -> args?.get("offset")?.jsonPrimitive?.int }

    private fun releaseIds(count: Int) = List(count) { "r$it" }

    @Test fun aServicesReleasesAreReadUntilThereAreNoOlderOnes() = runTest {
        server.helloJson = FakeMaServer.HELLO_2_11_1
        serveReleases(250)
        assertEquals(releaseIds(250), repository().artistAlbums("a", "deezer--a").map { it.itemId })
        assertEquals(listOf(null, 100, 200, 250), offsets())
        assertEquals(
            args {
                put("item_id", "a"); put("provider_instance_id_or_domain", "deezer--a"); put("limit", 500)
                put("offset", 100); put("sort_field", "release_date"); put("sort_direction", "desc")
            },
            sent[1].second,
        )
    }

    @Test fun releasesThatFillTheirPagesExactlyAreAllRead() = runTest {
        server.helloJson = FakeMaServer.HELLO_2_11_1
        serveReleases(200)
        assertEquals(releaseIds(200), repository().artistAlbums("a", "deezer--a").map { it.itemId })
        assertEquals(listOf(null, 100, 200), offsets())
    }

    @Test fun olderReleasesThatFailLeaveTheLoadedOnes() = runTest {
        server.helloJson = FakeMaServer.HELLO_2_11_1
        serveReleases(250, failsAt = 200)
        assertEquals(releaseIds(200), repository().artistAlbums("a", "deezer--a").map { it.itemId })
    }

    @Test fun olderReleasesStopAtAMaximum() = runTest {
        server.helloJson = FakeMaServer.HELLO_2_11_1
        serveReleases(5_000)
        assertEquals(1_100, repository().artistAlbums("a", "deezer--a").size)
    }

    @Test fun aShortOrEmptyServiceListingIsReadOnce() = runTest {
        server.helloJson = FakeMaServer.HELLO_2_11_1
        serveReleases(12)
        val repository = repository()
        assertEquals(12, repository.artistAlbums("a", "deezer--a").size)
        serveReleases(0)
        assertEquals(emptyList(), repository.artistAlbums("a", "deezer--a"))
        assertEquals(listOf(null, null), offsets())
    }

    @Test fun theLibrarysReleasesAreReadOnce() = runTest {
        server.helloJson = FakeMaServer.HELLO_2_11_1
        serveReleases(600, pageSize = 600)
        assertEquals(600, repository().artistAlbums("a", "library").size)
        assertEquals(listOf(null), offsets())
    }

    @Test fun anOlderServerIsNotAskedForOlderReleases() = runTest {
        serveReleases(250)
        assertEquals(100, repository().artistAlbums("a", "deezer--a").size)
        assertEquals(listOf(null), offsets())
    }

    @Test fun aLongPlaylistInOneReplyAndAnEmptyOneAreReadOnce() = runTest {
        server.helloJson = FakeMaServer.HELLO_2_11_1
        val tracks = List(1_000) { maJson.parseToJsonElement(Fixtures.playlistTrack(it + 1)) }
        answer("music/playlists/playlist_tracks") { Reply.Ok(JsonArray(tracks)) }
        val repository = repository()
        assertEquals(1_000, repository.playlistTracks("8", "library").size)
        reply("music/playlists/playlist_tracks", "[]")
        assertEquals(emptyList(), repository.playlistTracks("8", "library"))
        val expected = args { put("item_id", "8"); put("provider_instance_id_or_domain", "library"); put("limit", 0) }
        assertEquals(listOf(expected, expected), sent.map { it.second })
    }

    @Test fun aPlaylistSentInOneReplyIsWaitedForLonger() = runTest {
        answer("music/playlists/playlist_tracks") { Reply.Silent }
        suspend fun waited(hello: String): Long {
            server.helloJson = hello
            val repository = repository()
            val before = currentTime
            assertFailsWith<NoReplyException> { repository.playlistTracks("8", "library") }
            return currentTime - before
        }
        assertEquals(120_000, waited(FakeMaServer.HELLO_2_11_1))
        assertEquals(30_000, waited(FakeMaServer.HELLO_2_10_16))
    }

    @Test fun playlistTracksJoinsChunkedReply() = runTest {
        answer("music/playlists/playlist_tracks") {
            Reply.Chunked(
                partials = listOf(
                    array(Fixtures.playlistTrack(1), Fixtures.playlistTrack(2)),
                    array(Fixtures.playlistTrack(3), Fixtures.playlistTrack(4)),
                ),
                last = array(Fixtures.playlistTrack(5)),
            )
        }
        val tracks = repository().playlistTracks("8", "library")
        assertEquals((1..5).map { "Track $it" }, tracks.map { it.name })
    }

    @Test fun firstPlaylistTracksReadsOnlyTheFirstChunk() = runTest {
        answer("music/playlists/playlist_tracks") {
            Reply.Chunked(
                partials = listOf(array(Fixtures.playlistTrack(1), Fixtures.playlistTrack(2)), array(Fixtures.playlistTrack(3))),
                last = array(Fixtures.playlistTrack(4)),
            )
        }
        val repository = repository()
        assertEquals(listOf("Track 1", "Track 2"), repository.firstPlaylistTracks("8", "library").map { it.name })
        assertEquals(listOf("Track 1", "Track 2"), repository.firstPlaylistTracks("8", "library").map { it.name })
    }

    @Test fun firstPlaylistTracksOfAShortPlaylistIsTheWholeReply() = runTest {
        reply("music/playlists/playlist_tracks", "[${Fixtures.playlistTrack(1)}]")
        assertEquals(listOf("Track 1"), repository().firstPlaylistTracks("8", "library").map { it.name })
        assertFalse("limit" in sent.single().second!!)
    }

    @Test fun decodesSummaryFullAndMappingItems() = runTest {
        reply("music/albums/get", Fixtures.ALBUM_FULL)
        reply("music/albums/library_items", "[${Fixtures.ALBUM_SUMMARY}]")
        reply("music/recommendations/items", "[${Fixtures.ALBUM_MAPPING}]")
        reply("music/albums/album_tracks", "[${Fixtures.TRACK_WITHOUT_ALBUM}]")
        val repository = repository()

        val full = repository.item(MediaType.ALBUM, "21", "library")
        val summary = repository.library(LibraryKind.ALBUMS, 0, 100).items.single()
        val mapping = repository.rowItems(HomeRow("recently_played", "recommendations", "Recently played", null)).items.single()
        assertEquals(listOf("Midnight Avenue"), listOf(full, summary, mapping).map { it.name }.distinct())
        assertEquals(listOf(MediaType.ALBUM), listOf(full, summary, mapping).map { it.mediaType }.distinct())
        assertEquals("/music/midnight-thumb.jpg", full.art?.path)
        assertEquals("/music/midnight-thumb.jpg", summary.art?.path)
        assertEquals("/music/midnight.jpg", mapping.art?.path)
        assertTrue(listOf(full, summary, mapping).all { it.art?.proxyId == Fixtures.ALBUM_PROXY_ID })
        assertEquals("The Lanterns", full.artistNames)
        assertEquals(2021, full.year)

        val track = repository.albumTracks("21", "library").single()
        assertNull(track.album)
        assertNull(track.art)
        assertEquals("The Lanterns", track.artistNames)
        assertEquals(180, track.duration)
    }

    @Test fun decodingRunsOnTheGivenDispatcher() = runTest {
        reply("music/recommendations", Fixtures.RECOMMENDATIONS)
        reply("music/albums/library_items", "[${Fixtures.ALBUM_SUMMARY}]")
        reply("music/albums/get", Fixtures.ALBUM_FULL)
        reply("music/albums/album_tracks", "[${Fixtures.TRACK_WITHOUT_ALBUM}]")
        reply("music/search", Fixtures.SEARCH)
        val repository = repository()
        val counter = decoding!!
        val calls = listOf<suspend () -> Unit>(
            { repository.homeRowsReader()() },
            { repository.library(LibraryKind.ALBUMS, 0, 100) },
            { repository.item(MediaType.ALBUM, "21", "library") },
            { repository.albumTracks("21", "library") },
            { repository.search("lan") },
        )
        calls.forEach { call ->
            val before = counter.dispatches
            call()
            assertTrue(counter.dispatches > before)
        }
    }

    @Test fun serverErrorReachesCaller() = runTest {
        answer("music/search") { Reply.Fail(999, "boom") }
        answer("music/albums/library_items") { Reply.Fail(999, "boom") }
        val repository = repository()
        assertEquals(999, assertFailsWith<MaException> { repository.search("lan") }.errorCode)
        assertFailsWith<MaException> { repository.library(LibraryKind.ALBUMS, 0, 100) }
    }

    @Test fun popularShowsAtMostTen() = runTest {
        reply("music/artists/top_tracks", (1..12).joinToString(",", "[", "]") { Fixtures.playlistTrack(it) })
        val tracks = repository().artistTopTracks("2", "library")
        assertEquals(ArtistTracksKind.POPULAR, tracks.kind)
        assertEquals((1..10).map { "Track $it" }, tracks.tracks.map { it.name })
    }

    @Test fun withoutTopTracksTheArtistsOwnTracksShowNewestFirst() = runTest {
        reply("music/artists/top_tracks", "[]")
        reply(
            "music/artists/artist_tracks",
            (1..12).joinToString(",", "[", "]") { n ->
                """{"item_id":"$n","provider":"library","name":"Track $n","uri":"library://track/$n","media_type":"track",""" +
                    """"album":{"item_id":"a$n","provider":"library","name":"Album $n","media_type":"album","year":${2000 + n}}}"""
            },
        )
        val tracks = repository().artistTopTracks("2", "library")
        assertEquals(ArtistTracksKind.ARTIST, tracks.kind)
        assertEquals((12 downTo 3).map { "Track $it" }, tracks.shown(SortSection::default).map { it.name })
        assertEquals(listOf("music/artists/top_tracks", "music/artists/artist_tracks"), sent.map { it.first })
    }

    private fun albumJson(provider: String, itemId: String, name: String, mappings: String = "[]") =
        """{"item_id":"$itemId","provider":"$provider","name":"$name","uri":"$provider://album/$itemId","media_type":"album",""" +
            """"year":2021,"album_type":"album","provider_mappings":$mappings}"""

    private val artistMappings = listOf(
        ProviderMapping(itemId = "2", providerDomain = "filesystem_local", providerInstance = "filesystem--x"),
        ProviderMapping(itemId = "sp2", providerDomain = "spotify", providerInstance = "spotify--x"),
        ProviderMapping(itemId = "sp2b", providerDomain = "spotify", providerInstance = "spotify--x"),
    )

    private fun artistWith(mappings: List<ProviderMapping>, itemId: String = "2", provider: String = "library") =
        MediaItem(itemId = itemId, provider = provider, name = "Artist", mediaType = MediaType.ARTIST, providerMappings = mappings)

    private fun answerArtistAlbums(spotify: () -> Reply) = server.on("music/artists/artist_albums") { args ->
        sent += "music/artists/artist_albums" to args
        when (args?.get("provider_instance_id_or_domain")?.jsonPrimitive?.content) {
            "library" -> Reply.Ok(
                maJson.parseToJsonElement(
                    "[" + albumJson("library", "7", "Weather for Two", """[{"item_id":"sp7","provider_instance":"spotify--x"}]""") + "]",
                ),
            )
            "spotify--x", "spotify" -> spotify()
            else -> Reply.Ok(maJson.parseToJsonElement("[]"))
        }
    }

    @Test fun artistReleasesAddEachProvidersAlbumsOnce() = runTest {
        answerArtistAlbums {
            Reply.Ok(maJson.parseToJsonElement("[" + albumJson("spotify--x", "sp7", "Weather for Two") + "," + albumJson("spotify--x", "sp9", "Lantern Weather") + "]"))
        }
        val releases = repository().artistReleases("2", "library", { artistWith(artistMappings) })
        assertEquals(listOf("library://album/7", "spotify--x://album/sp9"), releases.all.map { it.uri })
        assertEquals(
            setOf("library" to "2", "filesystem--x" to "2", "spotify--x" to "sp2"),
            sent.map { (_, a) -> a!!.getValue("provider_instance_id_or_domain").jsonPrimitive.content to a.getValue("item_id").jsonPrimitive.content }.toSet(),
        )
        assertEquals(3, sent.size)
    }

    @Test fun anArtistsAlbumsAreMergedOffTheCallersThread() = runTest {
        answerArtistAlbums { Reply.Ok(maJson.parseToJsonElement("[]")) }
        repository().artistReleases("2", "library", { artistWith(artistMappings) })
        assertEquals(sent.size + 1, decoding!!.dispatches)
    }

    @Test fun aFailedProviderListingIsLeftOut() = runTest {
        answerArtistAlbums { Reply.Fail(999, "boom") }
        val releases = repository().artistReleases("2", "library", { artistWith(artistMappings) })
        assertEquals(listOf("library://album/7"), releases.all.map { it.uri })
    }

    @Test fun aProviderThatDoesNotAnswerIsLeftOut() = runTest {
        answerArtistAlbums { Reply.Silent }
        val releases = repository().artistReleases("2", "library", { artistWith(artistMappings) })
        assertEquals(listOf("library://album/7"), releases.all.map { it.uri })
    }

    @Test fun aConnectionLostWhileAProviderListsFailsThePage() = runTest {
        answerArtistAlbums { Reply.Silent }
        val repository = repository()
        val releases = async { runCatching { repository.artistReleases("2", "library", { artistWith(artistMappings) }) } }
        runCurrent(); server.drop()
        assertIs<NotConnectedException>(releases.await().exceptionOrNull())
    }

    @Test fun aProviderArtistIsNotAskedTwice() = runTest {
        answerArtistAlbums { Reply.Ok(maJson.parseToJsonElement("[" + albumJson("spotify--x", "sp9", "Lantern Weather") + "]")) }
        val releases = repository().artistReleases(
            "sp2",
            "spotify--x",
            { artistWith(listOf(ProviderMapping(itemId = "sp2", providerInstance = "spotify--x")), itemId = "sp2", provider = "spotify--x") },
        )
        assertEquals(listOf("spotify--x://album/sp9"), releases.all.map { it.uri })
        assertEquals(1, sent.size)
    }

    @Test fun aLibraryArtistOpenedFromAProviderItemAlsoListsTheLibrarysAlbums() = runTest {
        answerArtistAlbums { Reply.Ok(maJson.parseToJsonElement("[" + albumJson("spotify--x", "sp9", "Lantern Weather") + "]")) }
        val releases = repository().artistReleases("sp2", "spotify", { artistWith(artistMappings) })
        assertEquals(listOf("library://album/7", "spotify--x://album/sp9"), releases.all.map { it.uri })
        val asked = sent.map { (_, a) -> a!!.getValue("provider_instance_id_or_domain").jsonPrimitive.content to a.getValue("item_id").jsonPrimitive.content }
        assertEquals(setOf("spotify" to "sp2", "library" to "2", "filesystem--x" to "2"), asked.toSet())
        assertEquals(3, asked.size)
    }

    @Test fun aProviderThatCannotListArtistAlbumsIsNotAsked() = runTest {
        answerArtistAlbums { Reply.Ok(maJson.parseToJsonElement("[]")) }
        repository().artistReleases("2", "library", { artistWith(artistMappings) }, listsArtistAlbums = { it == "spotify--x" })
        val asked = sent.map { (_, a) -> a!!.getValue("provider_instance_id_or_domain").jsonPrimitive.content }
        assertEquals(listOf("library", "spotify--x"), asked.sorted())
    }

    private val albumByHollin = MediaItem(
        itemId = "7",
        provider = "library",
        name = "Weather for Two",
        uri = "library://album/7",
        mediaType = MediaType.ALBUM,
        artists = listOf(MediaItem(itemId = "2", provider = "library", mediaType = MediaType.ARTIST)),
    )

    @Test fun albumRowsAskForVersionsAndTheFirstArtistsReleases() = runTest {
        reply("music/albums/album_versions", "[" + albumJson("spotify--x", "sp8", "Weather for Two") + "]")
        reply("music/artists/get", """{"item_id":"2","provider":"library","media_type":"artist","provider_mappings":[{"item_id":"sp2","provider_instance":"spotify--x"}]}""")
        answerArtistAlbums { Reply.Ok(maJson.parseToJsonElement("[" + albumJson("spotify--x", "sp8", "Weather for Two") + "," + albumJson("spotify--x", "sp9", "Lantern Weather") + "]")) }
        val rows = repository().albumRows(albumByHollin)
        assertEquals(listOf("spotify--x://album/sp8"), rows.versions.map { it.uri })
        assertEquals(listOf("spotify--x://album/sp9"), rows.moreFromArtist.map { it.uri })
        assertEquals(
            args { put("item_id", "7"); put("provider_instance_id_or_domain", "library"); put("limit", 0) },
            sent.single { it.first == "music/albums/album_versions" }.second,
        )
    }

    @Test fun anAlbumRowThatFailsLeavesTheOther() = runTest {
        answer("music/albums/album_versions") { Reply.Fail(12, "Invalid command") }
        answer("music/artists/get") { Reply.Fail(999, "boom") }
        reply("music/artists/artist_albums", "[" + albumJson("library", "9", "Lantern Weather") + "]")
        val rows = repository().albumRows(albumByHollin)
        assertEquals(emptyList(), rows.versions)
        assertEquals(listOf("library://album/9"), rows.moreFromArtist.map { it.uri })
    }

    @Test fun anAlbumWithoutAnArtistPageStillHasVersions() = runTest {
        reply("music/albums/album_versions", "[" + albumJson("spotify--x", "sp8", "Weather for Two") + "]")
        val rows = repository().albumRows(albumByHollin.copy(artists = emptyList()))
        assertEquals(listOf("spotify--x://album/sp8"), rows.versions.map { it.uri })
        assertEquals(listOf("music/albums/album_versions"), sent.map { it.first })
    }

    private fun trackJson(provider: String, itemId: String, mappings: String = "[]") =
        """{"item_id":"$itemId","provider":"$provider","name":"Weather for Two","uri":"$provider://track/$itemId","media_type":"track","provider_mappings":$mappings}"""

    private val shownTrack = MediaItem(itemId = "1", provider = "library", name = "Weather for Two", uri = "library://track/1", mediaType = MediaType.TRACK)

    @Test fun trackRowsAskForEachAndForTheLibrarysOwnVersions() = runTest {
        reply("music/tracks/similar_tracks", "[" + trackJson("spotify--x", "sp5") + "]")
        reply("music/tracks/track_versions", "[" + trackJson("spotify--x", "sp2") + "]")
        reply("music/tracks/track_albums", "[" + albumJson("spotify--x", "sp9", "Lantern Weather") + "]")
        reply("music/get_library_item", trackJson("library", "2", """[{"item_id":"sp2","provider_instance":"spotify--x"}]"""))
        val rows = repository().trackRows(shownTrack)
        assertEquals(listOf("spotify--x://track/sp5"), rows.similar.map { it.uri })
        assertEquals(listOf("library://track/2"), rows.versions.map { it.uri })
        assertEquals(listOf("spotify--x://album/sp9"), rows.albums.map { it.uri })
        assertEquals(
            args { put("item_id", "1"); put("provider_instance_id_or_domain", "library"); put("limit", 25) },
            sent.single { it.first == "music/tracks/similar_tracks" }.second,
        )
    }

    @Test fun aTrackRowThatFailsLeavesTheOthers() = runTest {
        answer("music/tracks/similar_tracks") { Reply.Fail(12, "Invalid command") }
        reply("music/tracks/track_versions", "[" + trackJson("spotify--x", "sp2") + "]")
        answer("music/tracks/track_albums") { Reply.Fail(999, "boom") }
        answer("music/get_library_item") { Reply.Fail(999, "boom") }
        val rows = repository().trackRows(shownTrack)
        assertEquals(TrackRows(versions = rows.versions), rows)
        assertEquals(listOf("spotify--x://track/sp2"), rows.versions.map { it.uri })
    }
}
