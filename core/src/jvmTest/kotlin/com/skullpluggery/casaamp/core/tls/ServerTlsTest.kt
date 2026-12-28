package com.skullpluggery.casaamp.core.tls

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.api.ClientCertificateRequiredException
import com.skullpluggery.casaamp.core.api.KtorSocketFactory
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.server.ServerAddress
import com.skullpluggery.casaamp.core.server.discoveryHttpClient
import com.skullpluggery.casaamp.core.server.serverInfo
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.SettingsSessionStore
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.core.session.SignInResult
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.TlsVersion
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertIsNot
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds

private const val INFO = """{"server_id":"srv","server_version":"2.10.16","schema_version":65,"name":"Home"}"""
private const val ALIAS = "listener"

private enum class Proxy { Requires, AnswersWith400, DoesNotAsk }

class ServerTlsTest {
    private val authority = HeldCertificate.Builder().certificateAuthority(0).build()
    private val otherAuthority = HeldCertificate.Builder().certificateAuthority(0).build()
    private val serverIdentity = HeldCertificate.Builder().addSubjectAlternativeName("localhost").signedBy(authority).build()
    private val identity = HeldCertificate.Builder().signedBy(authority).build()
    private val strangeIdentity = HeldCertificate.Builder().signedBy(otherAuthority).build()
    private val trusted = HandshakeCertificates.Builder().addTrustedCertificate(authority.certificate).build()

    private val installed = mutableMapOf(ALIAS to identity, "stranger" to strangeIdentity)
    private val loads = AtomicInteger()
    private var chosen: String? = null
    private val aliasAsks = AtomicInteger()
    private val keys = ClientKeyStore { alias ->
        loads.incrementAndGet()
        installed[alias]?.let { ClientKey(it.keyPair.private, listOf(it.certificate)) }
    }
    private val tls = ServerTls(keys, lazyOf(trusted.trustManager)) {
        aliasAsks.incrementAndGet()
        chosen
    }
    private val stops = mutableListOf<() -> Unit>()

    @AfterTest
    fun tearDown() = stops.asReversed().forEach { it() }

    private fun server(proxy: Proxy, encrypted: Boolean = true): MockWebServer {
        val server = MockWebServer()
        val certificates = HandshakeCertificates.Builder().heldCertificate(serverIdentity).addTrustedCertificate(authority.certificate).build()
        if (encrypted) server.useHttps(certificates.sslSocketFactory(), false)
        when (proxy) {
            Proxy.Requires -> server.requireClientAuth()
            Proxy.AnswersWith400 -> server.requestClientAuth()
            Proxy.DoesNotAsk -> Unit
        }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                proxy == Proxy.AnswersWith400 && request.handshake?.peerCertificates.isNullOrEmpty() -> MockResponse().setResponseCode(400)
                request.path == "/info" -> MockResponse().setBody(INFO)
                request.path == "/ws" -> MockResponse().withWebSocketUpgrade(MusicAssistant)
                request.path == "/refused" -> MockResponse().setResponseCode(403)
                else -> MockResponse().setBody("image")
            }
        }
        server.start()
        stops += { server.shutdown() }
        return server
    }

    private val MockWebServer.baseUrl get() = url("/").toString().trimEnd('/')

    private fun OkHttpClient.Builder.secured() = tls.installOn(this)

    private fun ktor() = HttpClient(OkHttp) {
        engine { config { secured() } }
        install(WebSockets)
    }.also { stops += it::close }

    private val checks by lazy { discoveryHttpClient(OkHttp) { config { secured() } }.also { stops += it::close } }
    private val images by lazy { OkHttpClient.Builder().secured().build() }

    private suspend fun socket(server: MockWebServer) =
        KtorSocketFactory(ktor()).open(ServerAddress.parse(server.baseUrl)!!.wsUrl).run { incoming.first().also { close() } }

    private suspend fun check(server: MockWebServer) = checks.serverInfo(server.baseUrl, timeout = 10.seconds)

    private fun image(server: MockWebServer) = images.newCall(Request.Builder().url("${server.baseUrl}/imageproxy/1").build()).execute().use { it.body.string() }

    private suspend fun assertRefusedEverywhere(server: MockWebServer) {
        assertFailsWith<ClientCertificateRequiredException> { socket(server) }
        assertFailsWith<ClientCertificateRequiredException> { check(server) }
        assertFailsWith<ClientCertificateRequiredException> { image(server) }
    }

    private suspend fun assertServedEverywhere(server: MockWebServer) {
        assertEquals(INFO, socket(server))
        assertEquals("srv", check(server)?.serverId)
        assertEquals("image", image(server))
    }

    @Test
    fun withoutACertificateEveryConnectionSaysTheServerWantsOne() = runBlocking {
        assertRefusedEverywhere(server(Proxy.Requires))
        assertRefusedEverywhere(server(Proxy.AnswersWith400))
    }

    @Test
    fun withTheCertificateEveryConnectionSucceeds() = runBlocking {
        chosen = ALIAS
        assertServedEverywhere(server(Proxy.Requires))
        assertServedEverywhere(server(Proxy.AnswersWith400))
    }

    @Test
    fun theSameHoldsForTls12() = listOf(Proxy.Requires, Proxy.AnswersWith400).map { server(it) }.forEach { server ->
        val tls12 = ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS).tlsVersions(TlsVersion.TLS_1_2).build()
        val client = OkHttpClient.Builder().secured().connectionSpecs(listOf(tls12)).build()
        val ask = { client.newCall(Request.Builder().url(server.baseUrl).build()).execute().use { it.handshake?.tlsVersion } }
        chosen = null
        assertFailsWith<ClientCertificateRequiredException> { ask() }
        chosen = ALIAS
        assertEquals(TlsVersion.TLS_1_2, ask())
    }

    @Test
    fun choosingAndRemovingACertificateCountsFromTheNextConnection() = runBlocking {
        listOf(Proxy.Requires, Proxy.AnswersWith400).map { server(it) }.forEach { server ->
            chosen = null
            assertRefusedEverywhere(server)
            chosen = ALIAS
            assertServedEverywhere(server)
            chosen = null
            assertRefusedEverywhere(server)
        }
    }

    @Test
    fun aCertificateTheServerDoesNotTrustOrTheDeviceNoLongerHasIsRefused() = runBlocking {
        chosen = "stranger"
        assertRefusedEverywhere(server(Proxy.Requires))
        chosen = ALIAS
        installed -= ALIAS
        val server = server(Proxy.Requires)
        assertRefusedEverywhere(server)
        installed[ALIAS] = identity
        assertServedEverywhere(server)
    }

    @Test
    fun otherFailuresAreNotAboutTheCertificate() = runBlocking {
        val untrusting = ServerTls(keys) { ALIAS }.installOn(OkHttpClient.Builder()).build()
        val asking = server(Proxy.Requires)
        val untrusted = assertFailsWith<IOException> { untrusting.newCall(Request.Builder().url(asking.baseUrl).build()).execute() }
        assertIsNot<ClientCertificateRequiredException>(untrusted)
        assertRefusedEverywhere(asking)
        asking.shutdown()
        assertNull(check(asking))
        assertIsNot<ClientCertificateRequiredException>(assertFailsWith<IOException> { image(asking) })
    }

    @Test
    fun aServerThatDoesNotAskIsServedWithoutTouchingTheCertificateStore() = runBlocking {
        chosen = ALIAS
        val server = server(Proxy.DoesNotAsk)
        assertServedEverywhere(server)
        images.newCall(Request.Builder().url("${server.baseUrl}/refused").build()).execute().use { assertEquals(403, it.code) }
        assertEquals(0, loads.get())
    }

    @Test
    fun plainHttpNeverComesHere() = runBlocking {
        chosen = ALIAS
        assertServedEverywhere(server(Proxy.DoesNotAsk, encrypted = false))
        assertEquals(0, aliasAsks.get())
        assertEquals(0, loads.get())
    }

    @Test
    fun signingInAsksForACertificateAndKeepsTheOneChosen() = runBlocking {
        val server = server(Proxy.Requires)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { stops += { it.cancel() } }
        lateinit var session: MaSession
        val sessionTls = ServerTls(keys, lazyOf(trusted.trustManager)) { session.certificateFor(it) }
        val http = HttpClient(OkHttp) {
            engine { config { sessionTls.installOn(this) } }
            install(WebSockets)
        }.also { stops += it::close }
        val store = SettingsSessionStore(MapSettings())
        session = MaSession(MaClient(KtorSocketFactory(http), scope), store, "CasaAmp test", scope)
        session.start()
        withTimeout(30.seconds) {
            assertEquals(SignInResult.Failed(SignInError.CLIENT_CERTIFICATE), session.signIn(server.baseUrl, "listener", "pw"))
            session.chooseCertificate(server.baseUrl, ALIAS)
            assertEquals(SignInResult.Success, session.signIn(server.baseUrl, "listener", "pw"))
            assertIs<SessionState.Ready>(session.state.value)
            assertEquals(ALIAS, assertNotNull(store.load().active).clientCertificate)
            session.changeCertificate(null)
            session.state.first { it is SessionState.Connecting && it.certificateWanted }
            assertNull(assertNotNull(store.load().active).clientCertificate)
            session.changeCertificate(ALIAS)
            session.state.first { it is SessionState.Ready }
        }
        Unit
    }
}

/* Says hello, and accepts every sign-in. */
private object MusicAssistant : WebSocketListener() {
    private val messageId = Regex(""""message_id":"([^"]+)"""")

    override fun onOpen(webSocket: WebSocket, response: okhttp3.Response) {
        webSocket.send(INFO)
    }

    override fun onMessage(webSocket: WebSocket, text: String) {
        val id = messageId.find(text)?.groupValues?.get(1) ?: return
        val result = if ("auth/login" in text) """{"success":true,"access_token":"tok-1"}""" else """{"authenticated":true}"""
        webSocket.send("""{"message_id":"$id","result":$result}""")
    }

    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        webSocket.close(code, null)
    }
}
