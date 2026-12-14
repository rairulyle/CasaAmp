package com.skullpluggery.casaamp.core.api

import app.cash.turbine.test
import com.skullpluggery.casaamp.core.server.ServerAddress
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MaClientTest {
    private val server = FakeMaServer()

    private fun TestScope.connectedClient() =
        MaClient(server, backgroundScope).apply { connect(ServerAddress.parse("https://music.example.com")!!) }

    private suspend fun MaClient.awaitConnected() = state.filterIsInstance<ConnectionState.Connected>().first()

    @Test fun connectsAndReportsServerInfo() = runTest {
        val client = connectedClient()
        val connected = client.awaitConnected()
        assertEquals(65, connected.server.schemaVersion)
        assertEquals(1, connected.seq)
    }

    @Test fun callReturnsResult() = runTest {
        server.on("players/all") { Reply.Ok(buildJsonArray { add("p1") }) }
        val client = connectedClient()
        client.awaitConnected()
        assertEquals(buildJsonArray { add("p1") }, client.call("players/all"))
        assertEquals("players/all", server.received.single()["command"]!!.jsonPrimitive.content)
    }

    @Test fun callConcatenatesPartialResults() = runTest {
        server.on("music/tracks/library_items") {
            Reply.Chunked(listOf(buildJsonArray { add(1); add(2) }, buildJsonArray { add(3) }), buildJsonArray { add(4) })
        }
        val client = connectedClient()
        client.awaitConnected()
        assertEquals(buildJsonArray { add(1); add(2); add(3); add(4) }, client.call("music/tracks/library_items"))
    }

    @Test fun callThrowsMaExceptionOnFailure() = runTest {
        server.on("auth") { Reply.Fail(23, "Invalid or expired token") }
        val client = connectedClient()
        client.awaitConnected()
        assertEquals(23, assertFailsWith<MaException> { client.call("auth") }.errorCode)
    }

    @Test fun callFailsPromptlyWhenConnectionDrops() = runTest {
        server.on("players/all") { Reply.Silent }
        val client = connectedClient()
        client.awaitConnected()
        val call = async { runCatching { client.call("players/all") } }
        runCurrent(); server.drop(); runCurrent()
        assertIs<NotConnectedException>(call.await().exceptionOrNull())
        assertTrue(currentTime < 1_000)
    }

    @Test fun callTimesOutAfter30Seconds() = runTest {
        server.on("players/all") { Reply.Silent }
        val client = connectedClient()
        client.awaitConnected()
        assertFailsWith<NotConnectedException> { client.call("players/all") }
        assertEquals(30_000, currentTime)
    }

    @Test fun callWhenDisconnectedThrows() = runTest {
        assertFailsWith<NotConnectedException> { MaClient(server, backgroundScope).call("players/all") }
    }

    @Test fun emitsEventsAndSurvivesGarbage() = runTest {
        val client = connectedClient()
        client.awaitConnected()
        client.events.test {
            server.push("not json")
            server.push("""{"event":"player_updated","object_id":"p1","data":{}}""")
            assertEquals("p1", awaitItem().objectId)
        }
        assertIs<ConnectionState.Connected>(client.state.value)
    }

    @Test fun reconnectsWithBackoff() = runTest {
        val client = connectedClient()
        client.awaitConnected()
        server.refuse = true; server.drop(); runCurrent()
        assertIs<ConnectionState.Connecting>(client.state.value)
        advanceTimeBy(1_000 + 2_000 + 4_000 + 1); assertEquals(1 + 3, server.openCount)
        server.refuse = false
        advanceTimeBy(8_000 + 1)
        assertEquals(2, (client.state.value as ConnectionState.Connected).seq)
    }

    @Test fun socketWithoutHelloCountsAsFailedAttempt() = runTest {
        server.helloJson = null
        connectedClient()
        advanceTimeBy(10_000 + 1_000 + 1)
        assertEquals(2, server.openCount)
    }

    @Test fun disconnectStopsReconnecting() = runTest {
        val client = connectedClient()
        client.awaitConnected()
        client.disconnect(); advanceTimeBy(60_000)
        assertEquals(ConnectionState.Disconnected, client.state.value)
        assertEquals(1, server.openCount)
    }

    @Test fun reconnectDelayValues() = assertEquals(
        listOf(1, 2, 4, 8, 15, 15),
        listOf(0, 1, 2, 3, 4, 10).map { reconnectDelay(it).inWholeSeconds.toInt() },
    )
}
