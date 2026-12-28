package com.skullpluggery.casaamp.core.providers

import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.ProviderMapping
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private fun provider(
    instanceId: String,
    domain: String,
    name: String,
    type: String = "music",
    streaming: Boolean? = true,
    features: List<String> = listOf("search"),
    available: Boolean = true,
) = """{"type":"$type","domain":"$domain","name":"$name","instance_id":"$instanceId",""" +
    """"supported_features":${features.joinToString(",", "[", "]") { "\"$it\"" }},"available":$available,"is_streaming_provider":$streaming,""" +
    """"lookup_key":"$instanceId"}"""

private val PROVIDERS = listOf(
    provider("qobuz--a1", "qobuz", "Qobuz", features = listOf("search", "artist_albums")),
    provider("filesystem_local--x", "filesystem_local", "My Music"),
    provider("tidal--1", "tidal", "Tidal [Primary]"),
    provider("tidal--2", "tidal", "Tidal [Guest]"),
    provider("sendspin", "sendspin", "Sendspin", type = "player", streaming = null),
    provider("plex--p", "plex", "Plex", streaming = false),
).joinToString(",", "[", "]")

private fun manifest(domain: String, vararg variants: String) =
    """{"type":"music","domain":"$domain","name":"$domain","description":"","codeowners":[],"icon":"mdi-music",""" +
        """"icon_images":${variants.joinToString(",", "[", "]") { "\"$it\"" }}}"""

private val MANIFESTS = listOf(
    manifest("qobuz", "default"),
    manifest("filesystem_local", "default", "monochrome"),
    manifest("plex", "default", "dark"),
    manifest("tidal"),
).joinToString(",", "[", "]")

@OptIn(ExperimentalCoroutinesApi::class)
class ProvidersRepositoryTest {
    private val server = FakeMaServer()
    private var reply: Reply = Reply.Ok(maJson.parseToJsonElement(PROVIDERS))
    private var manifests: Reply = Reply.Ok(maJson.parseToJsonElement(MANIFESTS))
    private var icon: Reply = Reply.Ok(JsonPrimitive("data:image/svg+xml;base64,PHN2Zy8+"))

    init {
        server.on("providers") { reply }
        server.on("providers/manifests") { manifests }
        server.on("providers/icon") { icon }
    }

    private fun calls(command: String = "providers") = server.received.count { it["command"]?.jsonPrimitive?.content == command }

    @Test fun namesEachSourceWithTheIconTheServerHasForIt() = runTest {
        val signedIn = signedIn(server)
        val repository = ProvidersRepository(signedIn.client, signedIn.session, backgroundScope, StandardTestDispatcher(testScheduler))
        runCurrent()
        val names = repository.names.value
        assertEquals(ProviderSource("My Music", ProviderIconRef("srv", "filesystem_local", ProviderIconVariant.MONOCHROME)), names.sourceOf("filesystem_local--x"))
        assertEquals(ProviderSource("Qobuz", ProviderIconRef("srv", "qobuz", ProviderIconVariant.DEFAULT)), names.sourceOf("qobuz"))
        assertEquals(ProviderIconVariant.DARK, names.sourceOf("plex--p")?.icon?.variant)
        assertEquals(ProviderSource("Tidal [Guest]", null), names.sourceOf("tidal--2"))
        assertNull(names.sourceOf("spotify--z"))
        assertNull(ProviderNames.NONE.sourceOf("qobuz--a1"))
    }

    @Test fun theAccountsOfOneServiceAreOneSource() = runTest {
        val signedIn = signedIn(server)
        val repository = ProvidersRepository(signedIn.client, signedIn.session, backgroundScope, StandardTestDispatcher(testScheduler))
        runCurrent()
        val sources = repository.names.value.musicSources()
        assertEquals(listOf("filesystem_local", "plex--p", "qobuz", "tidal"), sources.map { it.key })
        assertEquals("Tidal [Primary]", sources.last().provider?.name)
        assertEquals(listOf("tidal--1", "tidal--2"), sources.last().instances)
    }

    @Test fun aFolderWhereBrowsingStartsHasItsProvidersIcon() = runTest {
        val signedIn = signedIn(server)
        val repository = ProvidersRepository(signedIn.client, signedIn.session, backgroundScope, StandardTestDispatcher(testScheduler))
        runCurrent()
        val names = repository.names.value
        fun source(path: String, provider: String, id: String = "root") = names.browsedSource(MediaItem(itemId = id, provider = provider, path = path))?.name
        assertEquals("Tidal [Guest]", source("tidal--2://", "tidal"))
        assertEquals("Tidal [Primary]", source("browse_group--tidal://", "tidal"))
        assertNull(source("tidal--2://albums", "tidal--2", id = "albums"))
        assertNull(source("spotify--z://", "spotify"))
    }

    @Test fun aProviderWithoutTheFeatureCannotBeBrowsed() = runTest {
        reply = Reply.Ok(maJson.parseToJsonElement("[${provider("files", "files", "Files", features = listOf("browse"))},${provider("line", "line", "Line in", type = "plugin")}]"))
        val signedIn = signedIn(server)
        val repository = ProvidersRepository(signedIn.client, signedIn.session, backgroundScope, StandardTestDispatcher(testScheduler))
        runCurrent()
        val names = repository.names.value
        assertEquals(listOf(true, false, false, true), listOf("files", "line", "live_sources", "browse_group--podcastfeed").map(names::canBrowse))
    }

    @Test fun aSearchCanBeOfTheLibraryOrAServiceThatSearches() = runTest {
        reply = Reply.Ok(
            maJson.parseToJsonElement(
                listOf(
                    provider("tidal--1", "tidal", "Tidal"),
                    provider("tidal--2", "tidal", "Tidal [Guest]"),
                    provider("builtin", "builtin", "Music Assistant", features = emptyList()),
                    provider("lyrics", "lyrics", "Lyrics", type = "metadata"),
                ).joinToString(",", "[", "]"),
            ),
        )
        val signedIn = signedIn(server)
        val repository = ProvidersRepository(signedIn.client, signedIn.session, backgroundScope, StandardTestDispatcher(testScheduler))
        assertEquals(listOf("library"), repository.names.value.searchSources().map { it.key })
        runCurrent()
        assertEquals(listOf("library", "tidal"), repository.names.value.searchSources().map { it.key })
    }

    @Test fun withoutTheManifestsEverySourceHasNoIconButKeepsItsName() = runTest {
        manifests = Reply.Fail(22, "Insufficient permissions")
        val signedIn = signedIn(server)
        val repository = ProvidersRepository(signedIn.client, signedIn.session, backgroundScope, StandardTestDispatcher(testScheduler))
        runCurrent()
        assertEquals(ProviderSource("My Music", null), repository.names.value.sourceOf("filesystem_local--x"))
    }

    @Test fun fetchesAnIconOncePerConnection() = runTest {
        val signedIn = signedIn(server)
        val repository = ProvidersRepository(signedIn.client, signedIn.session, backgroundScope, StandardTestDispatcher(testScheduler))
        runCurrent()
        val ref = ProviderIconRef("srv", "filesystem_local", ProviderIconVariant.MONOCHROME)
        val image = assertNotNull(repository.icon(ref))
        assertEquals("image/svg+xml", image.mimeType)
        assertEquals("<svg/>", image.bytes.decodeToString())
        repository.icon(ref)
        assertEquals(1, calls("providers/icon"))
        val args = server.received.last { it["command"]?.jsonPrimitive?.content == "providers/icon" }["args"].toString()
        assertEquals("""{"provider":"filesystem_local","variant":"monochrome"}""", args)
        server.drop(); advanceTimeBy(1_001); runCurrent()
        repository.icon(ref)
        assertEquals(2, calls("providers/icon"))
    }

    @Test fun requestsForOneIconAtOnceAskTheServerOnce() = runTest {
        val signedIn = signedIn(server)
        val repository = ProvidersRepository(signedIn.client, signedIn.session, backgroundScope, StandardTestDispatcher(testScheduler))
        runCurrent()
        val ref = ProviderIconRef("srv", "filesystem_local", ProviderIconVariant.MONOCHROME)
        val requests = List(3) { async { repository.icon(ref) } }
        assertEquals(3, requests.awaitAll().count { it != null })
        assertEquals(1, calls("providers/icon"))
    }

    @Test fun aRefNamedForAnotherServerIsNeverAskedOfThisOne() = runTest {
        val signedIn = signedIn(server)
        val repository = ProvidersRepository(signedIn.client, signedIn.session, backgroundScope, StandardTestDispatcher(testScheduler))
        runCurrent()
        assertNull(repository.icon(ProviderIconRef("another-server", "filesystem_local", ProviderIconVariant.MONOCHROME)))
        assertEquals(0, calls("providers/icon"))
    }

    @Test fun eachSourceNamesTheServerItsIconComesFrom() = runTest {
        val signedIn = signedIn(server)
        val repository = ProvidersRepository(signedIn.client, signedIn.session, backgroundScope, StandardTestDispatcher(testScheduler))
        runCurrent()
        assertEquals("srv", repository.names.value.sourceOf("qobuz--a1")?.icon?.serverId)
    }

    @Test fun noImageOrAFailedFetchIsNoIcon() = runTest {
        val signedIn = signedIn(server)
        val repository = ProvidersRepository(signedIn.client, signedIn.session, backgroundScope, StandardTestDispatcher(testScheduler))
        runCurrent()
        val ref = ProviderIconRef("srv", "tidal", ProviderIconVariant.DEFAULT)
        icon = Reply.Ok(JsonNull)
        assertNull(repository.icon(ref))
        icon = Reply.Fail(999, "busy")
        assertNull(repository.icon(ref.copy(variant = ProviderIconVariant.DARK)))
        icon = Reply.Ok(JsonPrimitive("data:image/svg+xml;base64,PHN2Zy8+"))
        assertNotNull(repository.icon(ref.copy(variant = ProviderIconVariant.DARK)))
        assertNull(repository.icon(ref))
        assertEquals(3, calls("providers/icon"))
    }

    @Test fun namesKnownInstancesAndDomains() = runTest {
        val signedIn = signedIn(server)
        val repository = ProvidersRepository(signedIn.client, signedIn.session, backgroundScope, StandardTestDispatcher(testScheduler))
        runCurrent()
        val names = repository.names.value
        assertEquals("Qobuz", names.nameOf("qobuz--a1"))
        assertEquals("My Music", names.nameOf("filesystem_local--x"))
        assertEquals("Tidal [Guest]", names.nameOf("tidal--2"))
        assertEquals("Qobuz", names.nameOf("qobuz"))
        assertEquals("My Music", names.nameOf("filesystem_local"))
    }

    @Test fun knowsWhichInstancesTheServerRanksAsItsOwn() = runTest {
        val signedIn = signedIn(server)
        val repository = ProvidersRepository(signedIn.client, signedIn.session, backgroundScope, StandardTestDispatcher(testScheduler))
        runCurrent()
        val names = repository.names.value
        assertEquals(true, names.isNonStreaming("plex--p"))
        assertEquals(true, names.isNonStreaming("sendspin"))
        assertEquals(false, names.isNonStreaming("qobuz--a1"))
        assertEquals(false, names.isNonStreaming("unknown--x"))
    }

    @Test fun knowsWhichProvidersListAnArtistsAlbums() = runTest {
        val signedIn = signedIn(server)
        val repository = ProvidersRepository(signedIn.client, signedIn.session, backgroundScope, StandardTestDispatcher(testScheduler))
        runCurrent()
        val names = repository.names.value
        assertEquals(true, names.listsArtistAlbums("qobuz--a1"))
        assertEquals(false, names.listsArtistAlbums("filesystem_local--x"))
        assertEquals(false, names.listsArtistAlbums("unknown--x"))
        assertEquals(true, ProviderNames.NONE.listsArtistAlbums("filesystem_local--x"))
    }

    @Test fun unknownOrAmbiguousGivesNull() = runTest {
        val signedIn = signedIn(server)
        val repository = ProvidersRepository(signedIn.client, signedIn.session, backgroundScope, StandardTestDispatcher(testScheduler))
        runCurrent()
        assertNull(repository.names.value.nameOf("spotify--z"))
        assertNull(repository.names.value.nameOf("tidal"))
        assertNull(repository.names.value.nameOf(""))
        assertNull(ProviderNames.NONE.nameOf("qobuz--a1"))
    }

    @Test fun readsOncePerConnectionAndAgainAfterAReconnect() = runTest {
        val signedIn = signedIn(server)
        val repository = ProvidersRepository(signedIn.client, signedIn.session, backgroundScope, StandardTestDispatcher(testScheduler))
        runCurrent()
        assertEquals(1, calls())
        advanceTimeBy(60_000); runCurrent()
        assertEquals(1, calls())
        reply = Reply.Ok(maJson.parseToJsonElement("[${provider("deezer--d", "deezer", "Deezer")}]"))
        server.drop(); advanceTimeBy(1_001); runCurrent()
        assertEquals(2, calls())
        assertEquals("Deezer", repository.names.value.nameOf("deezer--d"))
        assertNull(repository.names.value.nameOf("qobuz--a1"))
    }

    @Test fun aProviderThatGoesAwayIsKnownAtOnce() = runTest {
        val signedIn = signedIn(server)
        val repository = ProvidersRepository(signedIn.client, signedIn.session, backgroundScope, StandardTestDispatcher(testScheduler))
        runCurrent()
        fun plays(instance: String) = repository.names.value.canPlay(ProviderMapping("1", instance.substringBefore("--"), instance, true))
        assertEquals(listOf(true, true, true, false), listOf("filesystem_local--x", "tidal--1", "tidal--gone", "plex--gone").map(::plays))
        reply = Reply.Ok(maJson.parseToJsonElement("[${provider("filesystem_local--x", "filesystem_local", "My Music", streaming = false, available = false)}]"))
        server.push("""{"event":"providers_updated","object_id":null,"data":[]}""")
        runCurrent()
        assertEquals(false, plays("filesystem_local--x"))
        assertEquals("My Music", repository.names.value.nameOf("filesystem_local--x"))
        assertEquals(2, calls())
    }

    @Test fun aFailedReadKeepsWhatWasKnown() = runTest {
        val signedIn = signedIn(server)
        val repository = ProvidersRepository(signedIn.client, signedIn.session, backgroundScope, StandardTestDispatcher(testScheduler))
        runCurrent()
        reply = Reply.Fail(22, "Insufficient permissions")
        server.drop(); advanceTimeBy(1_001); runCurrent()
        assertEquals(2, calls())
        assertEquals("Qobuz", repository.names.value.nameOf("qobuz--a1"))
    }

    @Test fun aFailedReadIsTriedAgainWithBackoffUntilItSucceeds() = runTest {
        val good = reply
        reply = Reply.Fail(999, "busy")
        val signedIn = signedIn(server)
        val repository = ProvidersRepository(signedIn.client, signedIn.session, backgroundScope, StandardTestDispatcher(testScheduler))
        runCurrent()
        assertEquals(1, calls())
        advanceTimeBy(1_001); runCurrent()
        assertEquals(2, calls())
        assertEquals(ProviderNames.NONE, repository.names.value)
        reply = good
        advanceTimeBy(2_001); runCurrent()
        assertEquals(3, calls())
        assertEquals("Qobuz", repository.names.value.nameOf("qobuz--a1"))
        advanceTimeBy(60_000); runCurrent()
        assertEquals(3, calls())
    }

    @Test fun signingOutForgetsTheNames() = runTest {
        val signedIn = signedIn(server)
        val repository = ProvidersRepository(signedIn.client, signedIn.session, backgroundScope, StandardTestDispatcher(testScheduler))
        runCurrent()
        signedIn.session.signOut(); runCurrent()
        assertEquals(ProviderNames.NONE, repository.names.value)
    }
}
