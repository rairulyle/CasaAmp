package com.skullpluggery.casaamp.core.party

import com.skullpluggery.casaamp.core.SignedIn
import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.providers.ProvidersRepository
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val PARTY = """[{"type":"plugin","domain":"party","name":"Party","instance_id":"party--1","available":true}]"""
private const val JOIN = "https://music.example.com/?join=ABC123"

@OptIn(ExperimentalCoroutinesApi::class)
class PartyRepositoryTest {
    private val server = FakeMaServer()
    private var providers = PARTY
    private var guestAccess: Reply = Reply.Ok(JsonPrimitive(true))
    private var url: Reply = Reply.Ok(JsonPrimitive(JOIN))
    private var player: Reply = Reply.Ok(JsonPrimitive("living"))
    private val players = MutableStateFlow(listOf(Player(playerId = "living", name = "Living Room"), Player(playerId = "kitchen", name = "Kitchen")))

    init {
        server.on("providers") { Reply.Ok(maJson.parseToJsonElement(providers)) }
        server.on("providers/manifests") { Reply.Ok(maJson.parseToJsonElement("[]")) }
        server.on("config/providers/get_value") { guestAccess }
        server.on("party/url") { url }
        server.on("party/player") { player }
    }

    private fun calls(command: String) = server.received.filter { it["command"]?.jsonPrimitive?.content == command }

    private fun TestScope.repository(signedIn: SignedIn): PartyRepository {
        val names = ProvidersRepository(signedIn.client, signedIn.session, backgroundScope, StandardTestDispatcher(testScheduler)).names
        return PartyRepository(signedIn.client, signedIn.session, names, players, backgroundScope).also { runCurrent() }
    }

    private suspend fun TestScope.tell(event: String) {
        server.push("""{"event":"$event","object_id":null,"data":null}""")
        runCurrent()
    }

    private fun TestScope.shown(party: PartyRepository): MutableList<PartyCode> {
        val codes = mutableListOf<PartyCode>()
        backgroundScope.launch { party.code.collect(codes::add) }
        runCurrent()
        return codes
    }

    @Test fun offeredWithThePluginAndGuestAccess() = runTest {
        val party = repository(signedIn(server))
        assertTrue(party.offered.value)
        assertEquals("""{"instance_id":"party--1","key":"enable_guest_access"}""", calls("config/providers/get_value").last()["args"].toString())
        assertEquals(0, calls("party/url").size)
    }

    @Test fun notOfferedWithoutThePlugin() = runTest {
        providers = "[]"
        assertFalse(repository(signedIn(server)).offered.value)
        assertEquals(0, calls("config/providers/get_value").size)
    }

    @Test fun notOfferedWithoutGuestAccessOrToAnAccountThatMayNotKnow() = runTest {
        guestAccess = Reply.Ok(JsonPrimitive(false))
        val signedIn = signedIn(server)
        assertFalse(repository(signedIn).offered.value)
        guestAccess = Reply.Fail(22, "This command requires another scope")
        assertFalse(repository(signedIn).offered.value)
    }

    @Test fun followsGuestAccessWhenThePluginReloads() = runTest {
        val party = repository(signedIn(server))
        guestAccess = Reply.Ok(JsonPrimitive(false))
        tell("providers_updated")
        assertFalse(party.offered.value)
        guestAccess = Reply.Ok(JsonPrimitive(true))
        tell("providers_updated")
        assertTrue(party.offered.value)
        providers = "[]"
        tell("providers_updated")
        assertFalse(party.offered.value)
    }

    @Test fun looksAgainOnANewConnection() = runTest {
        val party = repository(signedIn(server))
        guestAccess = Reply.Ok(JsonPrimitive(false))
        server.drop(); advanceTimeBy(1_001); runCurrent()
        assertFalse(party.offered.value)
    }

    @Test fun showsTheServersLinkAndTheSpeakersName() = runTest {
        val codes = shown(repository(signedIn(server)))
        assertEquals(PartyCode.Loading, codes.first())
        val ready = assertIs<PartyCode.Ready>(codes.last())
        assertEquals(JOIN, ready.url)
        assertEquals("Living Room", ready.speakerName)
    }

    @Test fun aSpeakerThatIsNotKnownHasNoName() = runTest {
        player = Reply.Ok(JsonNull)
        assertEquals(null, assertIs<PartyCode.Ready>(shown(repository(signedIn(server))).last()).speakerName)
        player = Reply.Fail(999, null)
        assertEquals(null, assertIs<PartyCode.Ready>(shown(repository(signedIn(server))).last()).speakerName)
    }

    @Test fun aCodeThatIsLeftOnScreenIsKeptCurrent() = runTest {
        val codes = shown(repository(signedIn(server)))
        url = Reply.Ok(JsonPrimitive("https://music.example.com/?join=NEXT22"))
        player = Reply.Ok(JsonPrimitive("kitchen"))
        advanceTimeBy(60_001); runCurrent()
        val next = assertIs<PartyCode.Ready>(codes.last())
        assertEquals("https://music.example.com/?join=NEXT22", next.url)
        assertEquals("Kitchen", next.speakerName)
        url = Reply.Ok(JsonPrimitive(JOIN))
        tell("core_state_updated")
        assertEquals(JOIN, assertIs<PartyCode.Ready>(codes.last()).url)
    }

    @Test fun aFailedReadKeepsTheCodeButTheEndOfGuestAccessDoesNot() = runTest {
        val codes = shown(repository(signedIn(server)))
        url = Reply.Fail(999, null)
        tell("core_state_updated")
        assertIs<PartyCode.Ready>(codes.last())
        url = Reply.Ok(JsonNull)
        tell("core_state_updated")
        assertEquals(PartyCode.Failed, codes.last())
    }

    @Test fun aCodeThatNeverCameIsAFailure() = runTest {
        url = Reply.Fail(999, null)
        assertEquals(PartyCode.Failed, shown(repository(signedIn(server))).last())
    }

    @Test fun theLinkIsInNoText() = runTest {
        assertFalse("example" in shown(repository(signedIn(server))).last().toString())
    }
}
