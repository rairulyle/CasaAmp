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
private const val PLAIN = "http://music.example.com:8095"

@OptIn(ExperimentalCoroutinesApi::class)
class MaSessionUntrustedCertificateTest {
    private val server = FakeMaServer().apply {
        on("auth") { Reply.Ok(buildJsonObject { put("authenticated", true) }) }
    }
    private val store = SettingsSessionStore(MapSettings())

    private fun TestScope.session(vararg stored: StoredSession): MaSession {
        store.save(StoredAccounts(stored.toList(), stored.firstOrNull()?.id))
        return MaSession(MaClient(server, backgroundScope), store, "CasaAmp test", backgroundScope).also { it.start(); runCurrent() }
    }

    @Test fun aSignInSaysSoAtOnceAndSendsNothing() = runTest {
        val session = session()
        server.untrusted = { true }
        assertEquals(SignInResult.Failed(SignInError.CERTIFICATE_UNTRUSTED), session.signIn(URL, "dev", "pw"))
        assertEquals(0, currentTime)
        assertTrue(server.received.isEmpty())
        assertTrue(server.openedUrls.all { it.startsWith("wss://") })
    }

    @Test fun aSessionSaysSoKeepsItsAccountAndIsBackOnceTheCertificateIsTrusted() = runTest {
        val session = session(StoredSession(URL, "dev", "tok-1", "srv"))
        server.untrusted = { true }
        server.drop()
        advanceTimeBy(1_500); runCurrent()
        assertTrue(assertIs<SessionState.Connecting>(session.state.value).certificateUntrusted)
        assertEquals("tok-1", store.load().active?.token)
        server.untrusted = { false }
        advanceTimeBy(20_000); runCurrent()
        assertIs<SessionState.Ready>(session.state.value)
        assertTrue(server.openedUrls.all { it.startsWith("wss://") })
    }

    @Test fun anAddressChangeSaysSoAndKeepsTheOldAddress() = runTest {
        val session = session(StoredSession(URL, "dev", "tok-1", "srv"))
        server.untrusted = { "other" in it }
        assertEquals(ChangeAddressResult.Failed(ChangeAddressError.CERTIFICATE_UNTRUSTED), session.changeAddress(OTHER))
        assertEquals(URL, assertIs<SessionState.Ready>(session.state.value).baseUrl)
    }

    @Test fun leavingForAPlainAddressStillNeedsConsent() = runTest {
        val session = session(StoredSession(URL, "dev", "tok-1", "srv"))
        server.untrusted = { it.startsWith("wss://") }
        server.drop()
        advanceTimeBy(1_500); runCurrent()
        assertEquals(ChangeAddressResult.Failed(ChangeAddressError.NOT_ENCRYPTED), session.changeAddress(PLAIN))
        assertTrue(server.openedUrls.all { it.startsWith("wss://") })
    }
}
