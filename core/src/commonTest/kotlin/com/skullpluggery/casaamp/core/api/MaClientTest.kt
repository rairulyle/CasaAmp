package com.skullpluggery.casaamp.core.api

import app.cash.turbine.test
import com.skullpluggery.casaamp.core.server.ServerAddress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MaClientTest {
    private val server = FakeMaServer()

    private fun address(host: String) = ServerAddress.parse("https://$host")!!

    private fun TestScope.connectedClient() =
        MaClient(server, backgroundScope).apply { connect(address("music.example.com")) }

    private suspend fun MaClient.awaitConnected() = state.filterIsInstance<ConnectionState.Connected>().first()

    @Test fun connectsAndReportsServerInfo() = runTest {
        val client = connectedClient()
        val connected = client.awaitConnected()
        assertEquals(65, connected.server.schemaVersion)
        assertEquals(1, connected.seq)
    }

    @Test fun connectedCarriesTheBaseUrl() = runTest {
        val client = connectedClient()
        assertEquals("https://music.example.com", client.awaitConnected().baseUrl)
        client.connect(address("other.example.com"))
        val other = client.state.filterIsInstance<ConnectionState.Connected>().first { it.seq == 2 }
        assertEquals("https://other.example.com", other.baseUrl)
        assertEquals("wss://other.example.com/ws", server.openedUrls.last())
    }

    @Test fun callForAnotherAddressIsNeverSent() = runTest {
        server.on("auth") { Reply.Ok(JsonNull) }
        val client = connectedClient()
        client.awaitConnected()
        assertFailsWith<NotConnectedException> { client.call("auth", null, baseUrl = "https://other.example.com") }
        assertTrue(server.received.isEmpty())
        assertEquals(JsonNull, client.call("auth", null, baseUrl = "https://music.example.com"))
        assertEquals(1, server.received.size)
    }

    @Test fun callBoundToAConnectionIsNeverSentOnALaterOneToTheSameAddress() = runTest {
        server.on("auth") { Reply.Ok(JsonNull) }
        val client = connectedClient()
        val checked = client.awaitConnected()
        server.helloAt["wss://music.example.com/ws"] = """{"server_id":"someone-else","server_version":"2.10.16","schema_version":65}"""
        server.drop(); advanceTimeBy(1_001)
        val later = client.state.filterIsInstance<ConnectionState.Connected>().first { it.seq == 2 }
        assertEquals(checked.baseUrl, later.baseUrl)
        assertFailsWith<NotConnectedException> { client.call("auth", null, on = checked) }
        assertTrue(server.received.isEmpty())
        assertEquals(JsonNull, client.call("auth", null, on = later))
        assertEquals(1, server.received.size)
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

    private suspend fun FakeMaServer.pushChunk(vararg items: Int, partial: Boolean = true) {
        val messageId = received.last().messageId()
        push("""{"message_id":"$messageId","result":${items.toList()},"partial":$partial}""")
    }

    @Test fun eachChunkStartsTheWaitAgain() = runTest {
        server.on("music/tracks/library_items") { Reply.Silent }
        val client = connectedClient()
        client.awaitConnected()
        val call = async { client.call("music/tracks/library_items") }
        runCurrent()
        repeat(3) { advanceTimeBy(20_000); server.pushChunk(it) }
        advanceTimeBy(20_000); server.pushChunk(3, partial = false)
        assertEquals(buildJsonArray { add(0); add(1); add(2); add(3) }, call.await())
        assertEquals(80_000, currentTime)
    }

    @Test fun aReplyThatStopsHalfwayTimesOutAfterItsLastChunk() = runTest {
        server.on("music/tracks/library_items") { Reply.Silent }
        val client = connectedClient()
        client.awaitConnected()
        val call = async { runCatching { client.call("music/tracks/library_items") } }
        advanceTimeBy(20_000); server.pushChunk(1)
        assertIs<NoReplyException>(call.await().exceptionOrNull())
        assertEquals(50_000, currentTime)
    }

    @Test fun aReplyThatNeverEndsIsGivenUp() = runTest {
        server.on("music/tracks/library_items") { Reply.Silent }
        val client = connectedClient()
        client.awaitConnected()
        val call = async { runCatching { client.call("music/tracks/library_items") } }
        runCurrent()
        backgroundScope.launch { while (true) { server.pushChunk(1); delay(10_000) } }
        assertIs<NoReplyException>(call.await().exceptionOrNull())
        assertEquals(300_000, currentTime)
    }

    @Test fun aReplyThatGrowsWithoutEndIsRefused() = runTest {
        server.on("music/tracks/library_items") { Reply.Silent }
        val client = connectedClient()
        client.awaitConnected()
        val call = async { runCatching { client.call("music/tracks/library_items") } }
        runCurrent()
        val messageId = server.received.single().messageId()
        val chunk = """{"message_id":"$messageId","result":["${"x".repeat(4_000_000)}"],"partial":true}"""
        repeat(9) { server.push(chunk); runCurrent() }
        assertEquals(INVALID_DATA, assertIs<MaException>(call.await().exceptionOrNull()).errorCode)
        assertEquals(0, currentTime)
        assertIs<ConnectionState.Connected>(client.state.value)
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
        assertFailsWith<NoReplyException> { client.call("players/all") }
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

    private suspend fun TestScope.clientWaiting(untilAttempt: Int) = connectedClient().also {
        it.awaitConnected()
        server.refuse = true; server.drop(); runCurrent()
        advanceTimeBy((0 until untilAttempt).sumOf { attempt -> reconnectDelay(attempt).inWholeMilliseconds } + 1)
        assertEquals(1 + untilAttempt, server.openCount)
    }

    @Test fun aWaitingClientRetriesAtOnceWhenAsked() = runTest {
        val client = clientWaiting(untilAttempt = 4)
        advanceTimeBy(5_000)
        server.refuse = false
        client.retryNow(); runCurrent()
        assertEquals(2, (client.state.value as ConnectionState.Connected).seq)
    }

    @Test fun aFailedRetryGoesOnWithTheBackoff() = runTest {
        val client = clientWaiting(untilAttempt = 2)
        advanceTimeBy(2_000)
        client.retryNow(); runCurrent()
        assertEquals(4, server.openCount)
        advanceTimeBy(7_999)
        assertEquals(4, server.openCount)
        advanceTimeBy(2)
        assertEquals(5, server.openCount)
    }

    @Test fun aConnectedClientIgnoresBeingAskedToRetry() = runTest {
        val client = connectedClient()
        client.awaitConnected()
        client.retryNow(); advanceTimeBy(60_000)
        assertEquals(1, (client.state.value as ConnectionState.Connected).seq)
        assertEquals(1, server.openCount)
        server.refuse = true; server.drop(); runCurrent()
        assertEquals(1, server.openCount)
        advanceTimeBy(1_000 + 1_999)
        assertEquals(2, server.openCount)
    }

    @Test fun askingToRetryWithoutEndKeepsAttemptsASecondApart() = runTest {
        val client = clientWaiting(untilAttempt = 4)
        val before = server.openCount
        repeat(100) { client.retryNow(); advanceTimeBy(100) }
        assertEquals(10, server.openCount - before)
    }

    @Test fun askingToRetryDuringAnAttemptStartsNoSecondOne() = runTest {
        server.helloJson = null
        val client = connectedClient()
        runCurrent()
        repeat(3) { client.retryNow(); advanceTimeBy(1_000) }
        assertEquals(1, server.openCount)
        assertEquals(1, server.openSocketCount)
        server.push(FakeMaServer.HELLO_2_10_16); runCurrent()
        assertEquals(1, (client.state.value as ConnectionState.Connected).seq)
        assertEquals(1, server.openCount)
    }

    @Test fun anAttemptThatFailsAfterBeingAskedIsFollowedSoon() = runTest {
        val client = clientWaiting(untilAttempt = 3)
        server.refuse = false
        server.helloJson = null
        advanceTimeBy(8_000)
        assertEquals(5, server.openCount)
        client.retryNow(); advanceTimeBy(10_000)
        assertEquals(5, server.openCount)
        advanceTimeBy(1_001)
        assertEquals(6, server.openCount)
    }

    @Test fun aClientToldToDisconnectStaysSoWhenAskedToRetry() = runTest {
        val client = connectedClient()
        client.awaitConnected()
        client.disconnect(); client.retryNow(); advanceTimeBy(60_000)
        assertEquals(ConnectionState.Disconnected, client.state.value)
        assertEquals(1, server.openCount)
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

    @Test fun connectWithSameAddressIsNoOp() = runTest {
        val client = connectedClient()
        client.awaitConnected()
        client.connect(address("music.example.com"))
        runCurrent()
        assertEquals(1, (client.state.value as ConnectionState.Connected).seq)
        assertEquals(1, server.openCount)
    }

    @Test fun connectWithDifferentAddressReplacesConnectionWithoutDisconnected() = runTest {
        val client = MaClient(server, backgroundScope)
        val states = mutableListOf<ConnectionState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { client.state.toList(states) }
        client.connect(address("music.example.com"))
        client.awaitConnected()
        client.connect(address("other.example.com"))
        client.state.first { it is ConnectionState.Connected && it.seq == 2 }
        val afterFirstConnected = states.dropWhile { it !is ConnectionState.Connected }
        assertTrue(afterFirstConnected.none { it == ConnectionState.Disconnected }, "states: $states")
        assertEquals("wss://other.example.com/ws", server.openedUrls.last())
    }

    @Test fun disconnectThenConnectDoesNotLeaveStaleDisconnected() = runTest {
        val client = MaClient(server, backgroundScope)
        client.connect(address("music.example.com"))
        client.connect(address("other.example.com"))
        client.disconnect()
        client.connect(address("third.example.com"))
        runCurrent()
        assertIs<ConnectionState.Connected>(client.state.value)
        advanceTimeBy(60_000)
        assertIs<ConnectionState.Connected>(client.state.value)
        assertEquals(1, server.openSocketCount)
    }

    @Test fun disconnectFailsPendingCall() = runTest {
        server.on("players/all") { Reply.Silent }
        val client = connectedClient()
        client.awaitConnected()
        val call = async { runCatching { client.call("players/all") } }
        runCurrent(); client.disconnect(); runCurrent()
        assertIs<NotConnectedException>(call.await().exceptionOrNull())
    }

    @Test fun reconnectsAfterSocketIsCancelled() = runTest {
        val client = connectedClient()
        client.awaitConnected()
        server.drop(CancellationException("ping timeout")); runCurrent()
        assertIs<ConnectionState.Connecting>(client.state.value)
        advanceTimeBy(1_001)
        assertEquals(2, (client.state.value as ConnectionState.Connected).seq)
    }

    @Test fun slowEventCollectorDoesNotStallReplies() = runTest {
        server.on("players/all") { Reply.Ok(JsonNull) }
        val client = connectedClient()
        client.awaitConnected()
        backgroundScope.launch { client.events.collect { awaitCancellation() } }
        runCurrent()
        repeat(300) { server.push("""{"event":"player_updated","object_id":"p$it","data":{}}""") }
        assertEquals(JsonNull, client.call("players/all"))
        assertTrue(currentTime < 1_000)
    }

    @Test fun verifyTrueWhenServerAnswersTime() = runTest {
        server.on("time") { Reply.Ok(JsonPrimitive(1_765_700_000.25)) }
        val client = connectedClient()
        client.awaitConnected()
        assertTrue(client.verify())
        advanceTimeBy(60_000)
        assertEquals(1, server.openCount)
    }

    @Test fun verifyFalseAndReconnectsWhenSilent() = runTest {
        server.on("time") { Reply.Silent }
        val client = connectedClient()
        client.awaitConnected()
        assertFalse(client.verify())
        assertEquals(3_000, currentTime)
        advanceTimeBy(1_001)
        assertEquals(2, server.openCount)
        assertEquals(2, (client.state.value as ConnectionState.Connected).seq)
    }

    @Test fun verifyFalseWhenDisconnected() = runTest {
        assertFalse(MaClient(server, backgroundScope).verify())
        assertEquals(0, server.openCount)
    }

    @Test fun cancelledCallRemovesItsPendingEntry() = runTest {
        var calls = 0
        server.on("players/all") { if (calls++ == 0) Reply.Silent else Reply.Ok(JsonPrimitive("second")) }
        val client = connectedClient()
        client.awaitConnected()
        val first = launch { client.call("players/all") }
        runCurrent(); first.cancel(); runCurrent()
        server.pushLateReply(server.received.single().messageId())
        assertEquals(JsonPrimitive("second"), client.call("players/all"))
        assertEquals(1, (client.state.value as ConnectionState.Connected).seq)
    }

    @Test fun lateReplyAfterTimeoutIsIgnored() = runTest {
        var calls = 0
        server.on("players/all") { if (calls++ == 0) Reply.Silent else Reply.Ok(JsonPrimitive("second")) }
        val client = connectedClient()
        client.awaitConnected()
        assertFailsWith<NotConnectedException> { client.call("players/all") }
        server.pushLateReply(server.received.single().messageId())
        assertEquals(JsonPrimitive("second"), client.call("players/all"))
        assertEquals(1, (client.state.value as ConnectionState.Connected).seq)
    }

    @Test fun sendThrowingFailsTheCall() = runTest {
        val client = connectedClient()
        client.awaitConnected()
        server.sendFails = true
        assertFailsWith<NotConnectedException> { client.call("players/all") }
        assertTrue(currentTime < 1_000)
    }

    @Test fun sendStuckIsBoundedByCallTimeout() = runTest {
        val client = connectedClient()
        client.awaitConnected()
        server.sendHangs = true
        assertFailsWith<NotConnectedException> { client.call("players/all") }
        assertEquals(30_000, currentTime)
    }

    private fun JsonObject.messageId() = getValue("message_id").jsonPrimitive.content

    private suspend fun FakeMaServer.pushLateReply(messageId: String) = push(
        buildJsonObject {
            put("message_id", messageId)
            put("result", "late")
        }.toString()
    )

    @Test fun reconnectDelayValues() = assertEquals(
        listOf(1, 2, 4, 8, 15, 15),
        listOf(0, 1, 2, 3, 4, 10).map { reconnectDelay(it).inWholeSeconds.toInt() },
    )
}
