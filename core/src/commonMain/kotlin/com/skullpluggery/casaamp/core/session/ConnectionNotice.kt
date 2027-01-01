package com.skullpluggery.casaamp.core.session

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest

/* What the app says of a connection that is not there. One place on the screen says it, in words; everything else
   that has to wait for the connection only shows that it waits. */
enum class ConnectionNotice { CONNECTING, RECONNECTING, CERTIFICATE_WANTED, LOCAL_NETWORK_WANTED, CERTIFICATE_UNTRUSTED }

/* A connection that comes back sooner is not worth a word. */
internal val noticeAfter = 2.seconds

private fun SessionState.notice(): ConnectionNotice? = when (this) {
    is SessionState.Ready, is SessionState.SignedOut -> null
    is SessionState.Connecting -> when {
        certificateWanted -> ConnectionNotice.CERTIFICATE_WANTED
        localNetworkWanted -> ConnectionNotice.LOCAL_NETWORK_WANTED
        certificateUntrusted -> ConnectionNotice.CERTIFICATE_UNTRUSTED
        server != null -> ConnectionNotice.RECONNECTING
        else -> ConnectionNotice.CONNECTING
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun StateFlow<SessionState>.connectionNotices(): Flow<ConnectionNotice?> =
    map { it is SessionState.Connecting }.distinctUntilChanged().transformLatest { connecting ->
        emit(null)
        if (connecting) {
            delay(noticeAfter)
            emitAll(map { it.notice() })
        }
    }.distinctUntilChanged()

/* The system stops an app in the background without a word, and its connection is then dead on its return: `verify` ends one
   that is, and this returns once there is another. */
internal suspend fun StateFlow<SessionState>.awaitWorking(verify: suspend () -> Boolean) {
    val before = value as? SessionState.Ready ?: return
    if (!verify()) first { it is SessionState.Ready && it.seq != before.seq }
}

/* Whether the control that opens the speakers can only wait: without a connection, or, with none `chosen`, while it is not
   `settled` yet which one will be. */
fun speakerAwaited(notice: ConnectionNotice?, chosen: Boolean, settled: Boolean): Boolean = notice != null || (!chosen && !settled)
