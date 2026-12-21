package com.skullpluggery.casaamp.core.providers

import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private fun provider(
    instanceId: String,
    domain: String,
    name: String,
    type: String = "music",
    streaming: Boolean? = true,
    features: List<String> = listOf("search"),
) = """{"type":"$type","domain":"$domain","name":"$name","instance_id":"$instanceId",""" +
    """"supported_features":${features.joinToString(",", "[", "]") { "\"$it\"" }},"available":true,"is_streaming_provider":$streaming,""" +
    """"lookup_key":"$instanceId"}"""

private val PROVIDERS = listOf(
    provider("qobuz--a1", "qobuz", "Qobuz", features = listOf("search", "artist_albums")),
    provider("filesystem_local--x", "filesystem_local", "My Music"),
    provider("tidal--1", "tidal", "Tidal [Lyle]"),
    provider("tidal--2", "tidal", "Tidal [Guest]"),
    provider("sendspin", "sendspin", "Sendspin", type = "player", streaming = null),
    provider("plex--p", "plex", "Plex", streaming = false),
).joinToString(",", "[", "]")

@OptIn(ExperimentalCoroutinesApi::class)
class ProvidersRepositoryTest {
    private val server = FakeMaServer()
    private var reply: Reply = Reply.Ok(maJson.parseToJsonElement(PROVIDERS))

    init {
        server.on("providers") { reply }
    }

    private fun calls() = server.received.count { it["command"]?.jsonPrimitive?.content == "providers" }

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
