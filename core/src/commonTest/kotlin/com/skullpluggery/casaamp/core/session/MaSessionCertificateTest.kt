package com.skullpluggery.casaamp.core.session

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.Reply
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull

private const val URL = "https://music.example.com"
private const val ENDPOINT = "music.example.com:443"
private const val OTHER = "https://other.example.com"
private const val OTHER_ENDPOINT = "other.example.com:443"
private const val PLAIN = "http://192.0.2.20:8095"

@OptIn(ExperimentalCoroutinesApi::class)
class MaSessionCertificateTest {
    private val server = FakeMaServer().apply {
        on("auth/login") {
            Reply.Ok(
                buildJsonObject {
                    put("success", true)
                    put("access_token", "tok-new")
                },
            )
        }
        on("auth") { Reply.Ok(buildJsonObject { put("authenticated", true) }) }
        on("auth/logout") { Reply.Ok(null) }
    }
    private val store = SettingsSessionStore(MapSettings())
    private val dev = StoredSession(URL, "dev", "tok-1", "srv", clientCertificate = "home")
    private val guest = StoredSession(URL, "guest", "tok-2", "srv", clientCertificate = "home")

    /* Encrypted addresses are served only with one of `accepted`. */
    private fun TestScope.session(vararg stored: StoredSession, accepted: Set<String> = setOf("home")): MaSession {
        store.save(StoredAccounts(stored.toList(), stored.firstOrNull()?.id))
        val session = MaSession(MaClient(server, backgroundScope), store, "CasaAmp test", backgroundScope)
        server.wantsCertificate = { url ->
            url.startsWith("wss://") && session.certificateFor("${url.removePrefix("wss://").substringBefore('/')}:443") !in accepted
        }
        session.start(); runCurrent()
        return session
    }

    private fun certificates() = store.load().accounts.associate { it.username to it.clientCertificate }

    @Test fun aRefusalForWantOfACertificateIsKnownAtOnceAndOvercomeByChoosingOne() = runTest {
        val session = session()
        assertEquals(SignInResult.Failed(SignInError.CLIENT_CERTIFICATE), session.signIn(URL, "dev", "pw"))
        assertEquals(0, currentTime)
        session.chooseCertificate(URL, "home")
        assertEquals(SignInResult.Success, session.signIn(URL, "dev", "pw"))
        assertEquals(mapOf<String, String?>("dev" to "home"), certificates())
        assertEquals("home", session.accounts.value.single().clientCertificate)
    }

    @Test fun anUnreachableServerIsStillUnreachable() = runTest {
        val session = session()
        server.refuse = true
        assertEquals(SignInResult.Failed(SignInError.UNREACHABLE), session.signIn(URL, "dev", "pw"))
    }

    @Test fun aPlainAddressNeverHasACertificate() = runTest {
        val session = session()
        session.chooseCertificate(PLAIN, "home")
        assertEquals(SignInResult.Success, session.signIn(PLAIN, "dev", "pw"))
        assertEquals(mapOf<String, String?>("dev" to null), certificates())
    }

    @Test fun everyAccountOfAServerHasTheSameCertificate() = runTest {
        val session = session(dev, guest, accepted = setOf("home", "new"))
        assertIs<SessionState.Ready>(session.state.value)
        session.changeCertificate("new"); runCurrent()
        assertIs<SessionState.Ready>(session.state.value)
        assertEquals(mapOf<String, String?>("dev" to "new", "guest" to "new"), certificates())
        assertEquals(SignInResult.Success, session.use(guest.id))
        session.leave()
        assertEquals(SignInResult.Success, session.signIn(URL, "third", "pw"))
        assertEquals("new", certificates()["third"])
    }

    @Test fun removingTheCertificateConnectsAnewWithoutIt() = runTest {
        val session = session(dev)
        session.changeCertificate(null); runCurrent()
        assertNull(session.certificateFor(ENDPOINT))
        assertEquals(true, assertIs<SessionState.Connecting>(session.state.value).certificateWanted)
        assertEquals("tok-1", store.load().active?.token)
        session.changeCertificate("home"); runCurrent()
        assertIs<SessionState.Ready>(session.state.value)
    }

    @Test fun anotherAddressIsTriedWithTheAccountsCertificateAndKeepsIt() = runTest {
        val session = session(dev)
        assertEquals(ChangeAddressResult.Success, session.changeAddress(OTHER))
        assertEquals("home", session.certificateFor(OTHER_ENDPOINT))
        assertNull(session.certificateFor(ENDPOINT))
        assertEquals(mapOf<String, String?>("dev" to "home"), certificates())
        assertEquals(ChangeAddressResult.Success, session.changeAddress(PLAIN, acceptUnencrypted = true))
        assertEquals(mapOf<String, String?>("dev" to null), certificates())
    }

    @Test fun anAddressThatWantsACertificateIsReachedOnceOneIsChosen() = runTest {
        val session = session(StoredSession(PLAIN, "dev", "tok-1", "srv"))
        assertEquals(ChangeAddressResult.Failed(ChangeAddressError.CLIENT_CERTIFICATE), session.changeAddress(URL))
        assertIs<SessionState.Ready>(session.state.value)
        session.chooseCertificate(URL, "home")
        assertEquals(ChangeAddressResult.Success, session.changeAddress(URL))
        assertEquals(mapOf<String, String?>("dev" to "home"), certificates())
    }

    @Test fun aRemovedAccountsTokenIsStillRevokedBehindTheCertificate() = runTest {
        val away = StoredSession(OTHER, "dev", "tok-3", "srv2", clientCertificate = "home")
        server.helloAt["wss://other.example.com/ws"] = """{"server_id":"srv2","server_version":"2.10.16","schema_version":65}"""
        val session = session(dev, away)
        session.remove(away.id); runCurrent()
        assertEquals(1, server.receivedAt.count { (url, frame) -> "other" in url && frame["command"]?.jsonPrimitive?.content == "auth/logout" })
        assertNull(session.certificateFor(OTHER_ENDPOINT))
    }

    @Test fun accountsStoredBeforeCertificatesStillLoad() {
        val settings = MapSettings("accounts" to """{"accounts":[{"baseUrl":"$URL","username":"dev","token":"tok-1","serverId":"srv"}],"activeId":"srv/dev"}""")
        assertEquals(dev.copy(clientCertificate = null), SettingsSessionStore(settings).load().active)
    }

    @Test fun aStoredSessionNeverPrintsItsCertificate() = assertFalse("home" in dev.toString())
}
