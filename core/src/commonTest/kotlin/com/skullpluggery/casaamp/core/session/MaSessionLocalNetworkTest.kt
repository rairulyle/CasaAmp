package com.skullpluggery.casaamp.core.session

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.Reply
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val URL = "https://music.example.com"
private const val OTHER = "https://other.example.com"

@OptIn(ExperimentalCoroutinesApi::class)
class MaSessionLocalNetworkTest {
    private val server = FakeMaServer().apply {
        on("auth") { Reply.Ok(buildJsonObject { put("authenticated", true) }) }
    }
    private val store = SettingsSessionStore(MapSettings())

    private fun TestScope.session(vararg stored: StoredSession): MaSession {
        store.save(StoredAccounts(stored.toList(), stored.firstOrNull()?.id))
        return MaSession(MaClient(server, backgroundScope), store, "CasaAmp test", backgroundScope).also { it.start(); runCurrent() }
    }

    @Test fun aSignInWithoutTheLocalNetworkSaysSoAtOnce() = runTest {
        val session = session()
        server.localNetworkDenied = true
        assertEquals(SignInResult.Failed(SignInError.LOCAL_NETWORK), session.signIn(URL, "dev", "pw"))
        assertEquals(0, currentTime)
    }

    @Test fun aServerThatIsDownIsOnlyUnreachable() = runTest {
        val session = session()
        server.refuse = true
        assertEquals(SignInResult.Failed(SignInError.UNREACHABLE), session.signIn(URL, "dev", "pw"))
    }

    @Test fun aSessionThatLosesTheLocalNetworkSaysSoKeepsItsAccountAndIsBackOnceItIsAllowed() = runTest {
        val session = session(StoredSession(URL, "dev", "tok-1", "srv"))
        server.localNetworkDenied = true
        server.drop()
        advanceTimeBy(1_500); runCurrent()
        assertTrue(assertIs<SessionState.Connecting>(session.state.value).localNetworkWanted)
        assertEquals("tok-1", store.load().active?.token)
        advanceTimeBy(60_000)
        server.localNetworkDenied = false
        val before = currentTime
        session.localNetworkAllowed(); runCurrent()
        assertIs<SessionState.Ready>(session.state.value)
        assertEquals(before, currentTime)
    }

    @Test fun aSessionThatDoesNotWaitForTheLocalNetworkIsLeftAlone() = runTest {
        val session = session(StoredSession(URL, "dev", "tok-1", "srv"))
        session.localNetworkAllowed(); runCurrent()
        assertEquals(1, server.openCount)
    }

    @Test fun anAddressChangeWithoutTheLocalNetworkSaysSoAndKeepsTheOldAddress() = runTest {
        val session = session(StoredSession(URL, "dev", "tok-1", "srv"))
        server.localNetworkDenied = true
        assertEquals(ChangeAddressResult.Failed(ChangeAddressError.LOCAL_NETWORK), session.changeAddress(OTHER))
        assertEquals(URL, assertIs<SessionState.Ready>(session.state.value).baseUrl)
    }
}
