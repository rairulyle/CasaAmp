package com.skullpluggery.casaamp.core.api

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.fail
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class KtorSocketSilentPeerTest {
    @Test
    fun engineLevelPingEndsIncomingWhenThePeerGoesSilent() {
        val ending = collectAgainstSilentPeer(PING, bound = 10.seconds)
            ?: fail("The silent peer was not detected within 10 s with a ping every $PING")
        println("Silent peer detected: $ending")
    }

    @Test
    fun withoutAPingASilentPeerGoesUnnoticed() {
        assertNull(collectAgainstSilentPeer(ping = null, bound = PING * 5))
    }

    private fun collectAgainstSilentPeer(ping: Duration?, bound: Duration): String? {
        val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        thread(isDaemon = true) { runCatching { server.accept().use(::upgradeThenGoSilent) } }
        val http = HttpClient(OkHttp) {
            ping?.let { engine { config { pingInterval(it.inWholeMilliseconds, TimeUnit.MILLISECONDS) } } }
            install(WebSockets)
        }
        try {
            return runBlocking {
                val socket = KtorSocketFactory(http).open("ws://127.0.0.1:${server.localPort}/ws")
                val started = System.nanoTime()
                val ending = try {
                    withTimeout(bound) { socket.incoming.collect {} }
                    "completed"
                } catch (e: TimeoutCancellationException) {
                    return@runBlocking null
                } catch (e: Exception) {
                    "threw $e"
                }
                "$ending after ${(System.nanoTime() - started) / 1_000_000} ms"
            }
        } finally {
            http.close()
            server.close()
        }
    }

    private fun upgradeThenGoSilent(client: Socket) {
        val input = client.getInputStream()
        val request = StringBuilder()
        while (!request.endsWith("\r\n\r\n")) request.append(input.read().toChar())
        val key = request.lines().first { it.startsWith("Sec-WebSocket-Key:", ignoreCase = true) }
            .substringAfter(':').trim()
        val accept = Base64.getEncoder().encodeToString(
            MessageDigest.getInstance("SHA-1").digest((key + WEBSOCKET_GUID).toByteArray()),
        )
        client.getOutputStream().apply {
            write(
                ("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                    "Sec-WebSocket-Accept: $accept\r\n\r\n").toByteArray(),
            )
            flush()
        }
        @Suppress("ControlFlowWithEmptyBody")
        while (input.read() != -1) {}
    }

    private companion object {
        val PING = 200.milliseconds
        const val WEBSOCKET_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
    }
}
