package com.skullpluggery.casaamp.core.server

import com.skullpluggery.casaamp.core.dev.DevServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ServerCheckTest {
    private val dev = DevServer(0).apply { start() }
    private val http = HttpClient(OkHttp)

    @AfterTest
    fun tearDown() {
        http.close()
        dev.stop()
    }

    private fun found(serverId: String, port: Int = dev.boundPort) =
        checkNotNull(discoveredServerOf("127.0.0.1", port, mapOf("server_id" to serverId)))

    @Test
    fun confirmsTheServerThatAnsweredTheAnnouncement() = runBlocking {
        assertTrue(http.confirmServer(found("casaamp-dev-0000000000000001")))
    }

    @Test
    fun refusesAServerWithAnotherId() = runBlocking {
        assertFalse(http.confirmServer(found("someone-else")))
    }

    @Test
    fun refusesAnAddressWhereNothingAnswers() = runBlocking {
        val port = dev.boundPort
        dev.stop()
        assertFalse(http.confirmServer(found("casaamp-dev-0000000000000001", port)))
    }
}
