package com.skullpluggery.casaamp.core.session

import com.skullpluggery.casaamp.core.api.ServerInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionNoticeTest {
    private val server = ServerInfo("server", "2.10.0", 65)
    private val first = SessionState.Connecting("https://music.example.com", "listener")
    private val lost = first.copy(server = server)
    private val ready = SessionState.Ready(server, "listener", seq = 1, "https://music.example.com")

    private fun TestScope.noticesOf(state: MutableStateFlow<SessionState>): List<ConnectionNotice?> = mutableListOf<ConnectionNotice?>().also { seen ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { state.connectionNotices().toList(seen) }
    }

    @Test fun theFirstConnectSaysConnecting() = runTest {
        val seen = noticesOf(MutableStateFlow(first))
        assertEquals(listOf<ConnectionNotice?>(null), seen)
        delay(noticeAfter + 1.milliseconds)
        assertEquals(listOf(null, ConnectionNotice.CONNECTING), seen)
    }

    @Test fun aLostConnectionSaysReconnectingUntilItIsBack() = runTest {
        val state = MutableStateFlow<SessionState>(ready)
        val seen = noticesOf(state)
        state.value = lost
        delay(noticeAfter + 1.milliseconds)
        state.value = ready
        assertEquals(listOf(null, ConnectionNotice.RECONNECTING, null), seen)
    }

    @Test fun aFlapShorterThanTheDelaySaysNothing() = runTest {
        val state = MutableStateFlow<SessionState>(ready)
        val seen = noticesOf(state)
        repeat(3) {
            state.value = lost
            delay(1_000.milliseconds)
            state.value = ready
            delay(500.milliseconds)
        }
        assertEquals(listOf<ConnectionNotice?>(null), seen)
    }

    @Test fun aNewAttemptDoesNotStartTheDelayAgain() = runTest {
        val state = MutableStateFlow<SessionState>(lost)
        val seen = noticesOf(state)
        delay(noticeAfter - 1.milliseconds)
        state.value = lost.copy(certificateWanted = true)
        delay(2.milliseconds)
        state.value = lost
        assertEquals(listOf(null, ConnectionNotice.CERTIFICATE_WANTED, ConnectionNotice.RECONNECTING), seen)
    }

    @Test fun withoutTheLocalNetworkItSaysSoWhetherItEverWasConnectedOrNot() = runTest {
        listOf(first, lost).forEach { waiting ->
            val seen = noticesOf(MutableStateFlow(waiting.copy(localNetworkWanted = true)))
            delay(noticeAfter + 1.milliseconds)
            assertEquals(listOf(null, ConnectionNotice.LOCAL_NETWORK_WANTED), seen)
        }
    }

    @Test fun aCertificateThatIsNotTrustedIsSaidWhetherItEverWasConnectedOrNot() = runTest {
        listOf(first, lost).forEach { waiting ->
            val seen = noticesOf(MutableStateFlow(waiting.copy(certificateUntrusted = true)))
            delay(noticeAfter + 1.milliseconds)
            assertEquals(listOf(null, ConnectionNotice.CERTIFICATE_UNTRUSTED), seen)
        }
    }

    @Test fun signedOutAndConnectedSayNothing() = runTest {
        val state = MutableStateFlow<SessionState>(SessionState.SignedOut())
        val seen = noticesOf(state)
        delay(noticeAfter * 2)
        state.value = ready
        delay(noticeAfter * 2)
        assertEquals(listOf<ConnectionNotice?>(null), seen)
    }

    @Test fun theSpeakerIsAwaitedWhileThereIsNoConnectionOrNoneIsKnownYet() {
        assertTrue(speakerAwaited(ConnectionNotice.RECONNECTING, chosen = true, settled = true))
        assertTrue(speakerAwaited(ConnectionNotice.CONNECTING, chosen = false, settled = false))
        assertTrue(speakerAwaited(notice = null, chosen = false, settled = false))
        assertFalse(speakerAwaited(notice = null, chosen = true, settled = false))
        assertFalse(speakerAwaited(notice = null, chosen = false, settled = true))
    }
}
