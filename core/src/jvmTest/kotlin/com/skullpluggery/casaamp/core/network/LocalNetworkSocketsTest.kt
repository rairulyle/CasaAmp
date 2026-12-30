package com.skullpluggery.casaamp.core.network

import com.skullpluggery.casaamp.core.api.KtorSocketFactory
import com.skullpluggery.casaamp.core.api.LocalNetworkDeniedException
import com.skullpluggery.casaamp.core.dev.DevServer
import com.skullpluggery.casaamp.core.server.serverInfo
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.UnknownHostException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIsNot
import kotlin.test.assertNotNull

/* The loopback stands for the home network: `sameNetwork` says it is one. */
class LocalNetworkSocketsTest {
    private val server = DevServer(0)
    private var missing = true
    private val asked = mutableListOf<String>()
    private val names = mutableMapOf<String, List<String>>()

    /* What the system keeps the app from. */
    private var guarded = setOf("127.0.0.1", "192.168.1.10", "10.0.0.5")
    private var home = setOf("127.0.0.1")

    private val sockets = LocalNetworkSockets(
        missing = { missing },
        sameNetwork = { it.hostAddress in home },
        refuses = { address -> asked += address.address.hostAddress; address.address.hostAddress in guarded },
        dns = Dns { host -> names[host]?.map(InetAddress::getByName) ?: throw UnknownHostException(host) },
    )
    private val client = sockets.installOn(OkHttpClient.Builder()).build()

    @BeforeTest fun start() = server.start()

    @AfterTest fun stop() = server.stop()

    private fun admit(address: String) = sockets.admit(InetSocketAddress(InetAddress.getByName(address), 8095))

    private fun get(host: String) = client.newCall(Request.Builder().url("http://$host:${server.boundPort}/info").build()).execute().use { it.code }

    @Test fun aHomeAddressTheSystemRefusesIsNamedAsThatAtOnce() {
        listOf("192.168.1.10", "10.0.0.5").forEach { assertFailsWith<LocalNetworkDeniedException>(it) { admit(it) } }
        assertFailsWith<LocalNetworkDeniedException> { get("127.0.0.1") }
    }

    @Test fun withThePermissionNothingIsAskedOfTheSystem() {
        missing = false
        admit("192.168.1.10")
        assertEquals(200, get("127.0.0.1"))
        assertEquals(emptyList(), asked)
    }

    @Test fun anOverlaysAddressTheSystemLetsThroughIsNotHeldBack() {
        listOf("100.64.0.9", "100.100.100.100", "fd7a:115c:a1e0::9").forEach(::admit)
        assertEquals(3, asked.size)
    }

    @Test fun aHomeAddressThatGoesThroughAVpnIsNotHeldBack() {
        guarded = emptySet()
        admit("192.168.1.10")
    }

    @Test fun anOverlaysAddressTheSystemRefusesIsNamedToo() {
        guarded = setOf("100.64.0.9")
        assertFailsWith<LocalNetworkDeniedException> { admit("100.64.0.9") }
    }

    @Test fun anAddressOnTheInternetIsNeverTakenForAHomeOne() {
        home = setOf("2001:db8:0:0:0:0:0:7")
        guarded = setOf("192.0.2.1", "2001:db8:0:0:0:0:0:1", "2001:db8:0:0:0:0:0:7")
        listOf("192.0.2.1", "2001:db8::1").forEach(::admit)
        assertEquals(emptyList(), asked)
        assertFailsWith<LocalNetworkDeniedException> { admit("2001:db8::7") }
    }

    @Test fun aNameIsJudgedByTheAddressItLeadsTo() {
        names["music.example.com"] = listOf("127.0.0.1")
        names["box.tail1234.ts.net"] = listOf("127.0.0.1")
        names["nas"] = listOf("127.0.0.1")
        names.keys.forEach { assertFailsWith<LocalNetworkDeniedException>(it) { get(it) } }
        guarded = emptySet()
        names.keys.forEach { assertEquals(200, get(it), it) }
    }

    @Test fun aNameWithSeveralAddressesWorksThroughTheOneThatIsReached() {
        names["music.example.com"] = listOf("127.0.0.2", "127.0.0.1")
        guarded = setOf("127.0.0.2")
        home = setOf("127.0.0.1", "127.0.0.2")
        assertEquals(200, get("music.example.com"))
        client.connectionPool.evictAll()
        guarded = home
        assertFailsWith<LocalNetworkDeniedException> { get("music.example.com") }
    }

    @Test fun onlyALocalNameThatIsNotFoundIsPutDownToThePermission() {
        assertFailsWith<LocalNetworkDeniedException> { get("nas.local") }
        listOf("nas", "music.example.com", "box.tail1234.ts.net").forEach { host ->
            assertIsNot<LocalNetworkDeniedException>(assertFailsWith<UnknownHostException>(host) { get(host) })
        }
        missing = false
        assertFailsWith<UnknownHostException> { get("nas.local") }
    }

    @Test fun aServerThatIsDownIsNotPutDownToThePermission() {
        guarded = emptySet()
        server.stop()
        assertIsNot<LocalNetworkDeniedException>(assertFailsWith<Exception> { get("127.0.0.1") })
    }

    @Test fun theSessionsSocketAndTheServerCheckAreHeldToIt() = runBlocking {
        val http = HttpClient(OkHttp) {
            engine { config { sockets.installOn(this) } }
            install(WebSockets)
        }
        val base = "127.0.0.1:${server.boundPort}"
        assertFailsWith<LocalNetworkDeniedException> { KtorSocketFactory(http).open("ws://$base/ws") }
        assertFailsWith<LocalNetworkDeniedException> { http.serverInfo("http://$base") }
        missing = false
        assertNotNull(KtorSocketFactory(http).open("ws://$base/ws").incoming.first())
        assertNotNull(http.serverInfo("http://$base"))
        http.close()
    }
}
