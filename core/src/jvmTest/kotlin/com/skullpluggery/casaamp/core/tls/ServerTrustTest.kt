package com.skullpluggery.casaamp.core.tls

import com.skullpluggery.casaamp.core.api.CertificateUntrustedException
import com.skullpluggery.casaamp.core.api.ConnectionFailure
import com.skullpluggery.casaamp.core.api.ConnectionTrouble
import com.skullpluggery.casaamp.core.api.KtorSocketFactory
import com.skullpluggery.casaamp.core.api.connectionFailureOf
import com.skullpluggery.casaamp.core.server.discoveryHttpClient
import com.skullpluggery.casaamp.core.server.serverInfo
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

private const val INFO = """{"server_id":"srv","server_version":"2.10.16","schema_version":65,"name":"Home"}"""

class ServerTrustTest {
    private val authority = HeldCertificate.Builder().certificateAuthority(0).build()
    private val otherAuthority = HeldCertificate.Builder().certificateAuthority(0).build()
    private val stops = mutableListOf<() -> Unit>()

    @AfterTest
    fun tearDown() = stops.asReversed().forEach { it() }

    private fun forHost(name: String = "localhost") = HeldCertificate.Builder().addSubjectAlternativeName(name)

    private fun server(identity: HeldCertificate): MockWebServer = MockWebServer().apply {
        useHttps(HandshakeCertificates.Builder().heldCertificate(identity).build().sslSocketFactory(), false)
        repeat(3) { enqueue(MockResponse().setBody(INFO)) }
        start()
        stops += { shutdown() }
    }

    private fun tlsTrusting(vararg authorities: HeldCertificate) =
        ServerTls({ null }, lazyOf(HandshakeCertificates.Builder().apply { authorities.forEach { addTrustedCertificate(it.certificate) } }.build().trustManager)) { null }

    private val MockWebServer.baseUrl get() = url("/").toString().trimEnd('/')

    private suspend fun check(server: MockWebServer, tls: ServerTls, onFailure: (ConnectionFailure) -> Unit = {}) =
        discoveryHttpClient(OkHttp) { config { tls.installOn(this) } }.use { it.serverInfo(server.baseUrl, timeout = 10.seconds, onFailure) }

    private fun assertRefused(server: MockWebServer, tls: ServerTls) = runBlocking {
        var told: ConnectionFailure? = null
        assertFailsWith<CertificateUntrustedException> { check(server, tls) { told = it } }
        assertEquals(ConnectionTrouble.CERTIFICATE_UNTRUSTED, told?.trouble)

        val sockets = HttpClient(OkHttp) {
            engine { config { tls.installOn(this) } }
            install(WebSockets)
        }.also { stops += it::close }
        val socket = assertFails { KtorSocketFactory(sockets).open("${server.baseUrl.replace("https", "wss")}/ws") }
        assertEquals(ConnectionTrouble.CERTIFICATE_UNTRUSTED, connectionFailureOf(socket).trouble)

        val images = tls.installOn(OkHttpClient.Builder()).build()
        val image = assertFailsWith<IOException> { images.newCall(Request.Builder().url("${server.baseUrl}/imageproxy/1").build()).execute() }
        assertEquals(ConnectionTrouble.CERTIFICATE_UNTRUSTED, connectionFailureOf(image).trouble)

        assertEquals(0, server.requestCount)
    }

    @Test
    fun aCertificateOfAnInstalledAuthorityIsAccepted() = runBlocking {
        val server = server(forHost().signedBy(authority).build())
        assertEquals("srv", check(server, tlsTrusting(otherAuthority, authority))?.serverId)
    }

    @Test
    fun theSameCertificateIsRefusedWithoutThatAuthority() {
        val server = server(forHost().signedBy(authority).build())
        assertRefused(server, tlsTrusting(otherAuthority))
        assertRefused(server, ServerTls({ null }) { null })
    }

    @Test
    fun aSelfSignedCertificateIsRefused() = assertRefused(server(forHost().build()), tlsTrusting(authority))

    @Test
    fun anExpiredCertificateIsRefusedThoughItsAuthorityIsTrusted() {
        val now = System.currentTimeMillis()
        val expired = forHost().validityInterval(now - 2.days.inWholeMilliseconds, now - 1.days.inWholeMilliseconds).signedBy(authority).build()
        assertRefused(server(expired), tlsTrusting(authority))
    }

    @Test
    fun aCertificateForAnotherHostIsRefusedThoughItsAuthorityIsTrusted() =
        assertRefused(server(forHost("music.example.com").signedBy(authority).build()), tlsTrusting(authority))
}
