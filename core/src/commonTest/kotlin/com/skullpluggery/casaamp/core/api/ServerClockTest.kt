package com.skullpluggery.casaamp.core.api

import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ServerClockTest {
    private val server = FakeMaServer()

    private fun TestScope.localNow() = 400.0 + testScheduler.currentTime / 1000.0

    @Test fun measuresOffsetOnEachConnection() = runTest {
        var serverTime = 1000.0
        server.on("time") { Reply.Ok(JsonPrimitive(serverTime)) }
        val signedIn = signedIn(server)
        val clock = ServerClock(signedIn.client, signedIn.session, backgroundScope) { localNow() }
        runCurrent()
        assertEquals(1000.0, clock.now(), 1e-9)
        advanceTimeBy(5_000)
        assertEquals(1005.0, clock.now(), 1e-9)

        serverTime = 2000.0
        server.drop(); advanceTimeBy(1_000); runCurrent()
        assertEquals(2, (signedIn.session.state.value as SessionState.Ready).seq)
        assertEquals(2000.0, clock.now(), 1e-9)
        assertEquals(2, server.received.count { it["command"]?.jsonPrimitive?.content == "time" })
    }

    @Test fun retriesTimeUntilItSucceeds() = runTest {
        var failing = true
        server.on("time") { if (failing) Reply.Fail(999, "boom") else Reply.Ok(JsonPrimitive(1000.0)) }
        val signedIn = signedIn(server)
        val clock = ServerClock(signedIn.client, signedIn.session, backgroundScope) { localNow() }
        runCurrent()
        assertEquals(localNow(), clock.now(), 1e-9)
        failing = false
        advanceTimeBy(1_001)
        assertEquals(1000.001, clock.now(), 1e-6)
        assertEquals(2, server.received.count { it["command"]?.jsonPrimitive?.content == "time" })
    }

    @Test fun offsetStaysZeroWhenTimeFails() = runTest {
        server.on("time") { Reply.Fail(999, "boom") }
        val signedIn = signedIn(server)
        val clock = ServerClock(signedIn.client, signedIn.session, backgroundScope) { localNow() }
        runCurrent()
        assertEquals(localNow(), clock.now(), 1e-9)
    }

    @Test fun measuredResetsOnSignOut() = runTest {
        server.on("time") { Reply.Ok(JsonPrimitive(1000.0)) }
        server.on("auth/logout") { Reply.Ok(JsonPrimitive(true)) }
        val signedIn = signedIn(server)
        val clock = ServerClock(signedIn.client, signedIn.session, backgroundScope) { localNow() }
        runCurrent()
        assertTrue(clock.measured)
        signedIn.session.signOut()
        runCurrent()
        assertTrue(signedIn.session.state.value is SessionState.SignedOut)
        assertFalse(clock.measured)
    }
}
