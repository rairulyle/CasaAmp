package com.skullpluggery.casaamp.core.server

import com.skullpluggery.casaamp.core.api.ConnectionFailure
import com.skullpluggery.casaamp.core.api.ConnectionTrouble
import com.skullpluggery.casaamp.core.dev.DevServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondBytesWriter
import io.ktor.server.response.respondRedirect
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.utils.io.writeStringUtf8
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

private const val DEV_ID = "casaamp-dev-0000000000000001"

class ServerCheckTest {
    private val dev = DevServer(0).apply { start() }
    private val http = HttpClient(OkHttp)
    private val stops = mutableListOf<() -> Unit>()

    @AfterTest
    fun tearDown() {
        stops.forEach { it() }
        http.close()
        dev.stop()
    }

    private fun found(serverId: String, port: Int = dev.boundPort) =
        checkNotNull(discoveredServerOf("127.0.0.1", port, mapOf("server_id" to serverId)))

    /* A responder on the network that answers /info however the test says. */
    private fun responder(answer: suspend ApplicationCall.() -> Unit): Int {
        val server = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
            routing { get("/info") { call.answer() } }
        }.start(wait = false)
        stops += { server.stop(gracePeriodMillis = 0, timeoutMillis = 1_000) }
        return runBlocking { server.engine.resolvedConnectors().first().port }
    }

    private val info = """{"server_id":"$DEV_ID","server_version":"2.10.16","schema_version":65}"""

    @Test
    fun readsWhatATypedAddressSaysAboutItself() = runBlocking {
        val info = checkNotNull(http.serverInfo("http://127.0.0.1:${dev.boundPort}"))
        assertEquals(DEV_ID to "CasaAmp Dev", info.serverId to info.name)
        val html = responder { respondText("<html>not a server</html>", ContentType.Text.Html) }
        assertEquals(null, http.serverInfo("http://127.0.0.1:$html"))
    }

    @Test
    fun saysWhyAnAddressIsNoServer() = runBlocking {
        val told = mutableListOf<ConnectionFailure>()
        val check: suspend (Int) -> Unit = { port -> assertEquals(null, http.serverInfo("http://127.0.0.1:$port", onFailure = told::add)) }
        check(responder { respondText("<html>not a server</html>", ContentType.Text.Html) })
        check(responder { respondText("no", status = HttpStatusCode.BadGateway) })
        check(dev.boundPort.also { dev.stop() })
        assertEquals(listOf(ConnectionTrouble.NOT_THE_SERVER to 200, ConnectionTrouble.NOT_THE_SERVER to 502, ConnectionTrouble.REFUSED to null), told.map { it.trouble to it.httpStatus })
    }

    @Test
    fun confirmsTheServerThatAnsweredTheAnnouncement() = runBlocking {
        assertTrue(http.confirmServer(found(DEV_ID)))
    }

    @Test
    fun refusesAServerWithAnotherId() = runBlocking {
        assertFalse(http.confirmServer(found("someone-else")))
    }

    @Test
    fun refusesAnAddressWhereNothingAnswers() = runBlocking {
        val port = dev.boundPort
        dev.stop()
        assertFalse(http.confirmServer(found(DEV_ID, port)))
    }

    @Test
    fun refusesAnOversizedReplyEvenIfItStartsAsServerInfo() = runBlocking {
        val port = responder { respondText(info + " ".repeat(1_000_000), ContentType.Application.Json) }
        assertFalse(http.confirmServer(found(DEV_ID, port)))
    }

    @Test
    fun refusesAnOversizedReplyWithoutALength() = runBlocking {
        val port = responder {
            respondBytesWriter(ContentType.Application.Json) {
                writeStringUtf8(info)
                repeat(100) { writeStringUtf8(" ".repeat(10_000)) }
            }
        }
        assertFalse(http.confirmServer(found(DEV_ID, port)))
    }

    @Test
    fun aRedirectIsNeverFollowed() = runBlocking {
        var hits = 0
        val target = responder {
            hits++
            respondText(info, ContentType.Application.Json)
        }
        val port = responder { respondRedirect("http://127.0.0.1:$target/info") }
        discoveryHttpClient(OkHttp).use { discovery -> assertFalse(discovery.confirmServer(found(DEV_ID, port))) }
        assertEquals(0, hits)
    }

    @Test
    fun aRedirectFollowedByAnotherClientStillDoesNotConfirm() = runBlocking {
        val port = responder { respondRedirect("http://127.0.0.1:${dev.boundPort}/info") }
        assertFalse(http.confirmServer(found(DEV_ID, port)))
    }

    @Test
    fun aSlowDripEndsAtTheTimeout() = runBlocking {
        val port = responder {
            respondBytesWriter(ContentType.Application.Json) {
                info.forEach {
                    writeStringUtf8(it.toString())
                    flush()
                    delay(200)
                }
            }
        }
        val took = measureTime { assertFalse(http.confirmServer(found(DEV_ID, port))) }
        assertTrue(took < 3.seconds, "took $took")
    }
}
