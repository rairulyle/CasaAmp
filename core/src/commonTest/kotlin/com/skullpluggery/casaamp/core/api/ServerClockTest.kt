package com.skullpluggery.casaamp.core.api

import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.roundToInt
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
    }

    /* The server's clock is 600 s ahead of the local one, plus `ahead`. Each reply is as late as `lateness` says, all of
       it on the way back. */
    private fun TestScope.answerTime(ahead: () -> Double = { 0.0 }, lateness: (sample: Int) -> Long) {
        var sample = 0
        server.on("time") {
            val serverTime = localNow() + 600 + ahead()
            val messageId = server.received.last().getValue("message_id").jsonPrimitive.content
            val late = lateness(sample++)
            backgroundScope.launch { delay(late); server.push("""{"message_id":"$messageId","result":$serverTime}""") }
            Reply.Silent
        }
    }

    @Test fun theQuickestReplyCounts() = runTest {
        answerTime { sample -> if (sample == 2) 20 else 800 }
        val signedIn = signedIn(server)
        val clock = ServerClock(signedIn.client, signedIn.session, backgroundScope) { localNow() }
        advanceTimeBy(5_000)
        assertEquals(localNow() + 600, clock.now(), 0.011)
    }

    @Test fun aServerClockThatIsSetAnewIsNoticedOnTheSameConnection() = runTest {
        var ahead = 0.0
        answerTime({ ahead }) { sample -> if (sample < 5) 0 else 200 }
        val signedIn = signedIn(server)
        val clock = ServerClock(signedIn.client, signedIn.session, backgroundScope) { localNow() }
        runCurrent()
        assertEquals(localNow() + 600, clock.now(), 1e-3)
        ahead = 30.0
        advanceTimeBy(302_000)
        assertEquals(localNow() + 630, clock.now(), 0.101)
        assertEquals(1, server.openCount)
    }

    @Test fun aLaterMeasurementThatFailsKeepsTheClock() = runTest {
        var failing = false
        server.on("time") { if (failing) Reply.Fail(999, "boom") else Reply.Ok(JsonPrimitive(localNow() + 600)) }
        val signedIn = signedIn(server)
        val clock = ServerClock(signedIn.client, signedIn.session, backgroundScope) { localNow() }
        runCurrent()
        failing = true
        advanceTimeBy(400_000)
        assertTrue(clock.measured)
        assertEquals(localNow() + 600, clock.now(), 1e-6)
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

    @Test fun theRecentRoundTripsAreKeptForThisConnectionOnly() = runTest {
        answerTime { sample -> 10L * (sample + 1) }
        val signedIn = signedIn(server)
        val clock = ServerClock(signedIn.client, signedIn.session, backgroundScope) { localNow() }
        advanceTimeBy(5_000)
        assertEquals(listOf(10, 20, 30, 40, 50), clock.roundTrips.value.map { (it * 1000).roundToInt() })

        advanceTimeBy(30 * 60_000)
        assertEquals(25, clock.roundTrips.value.size)

        server.drop()
        runCurrent()
        assertEquals(emptyList(), clock.roundTrips.value)
    }
}
