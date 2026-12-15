package com.skullpluggery.casaamp.core.api

import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlin.concurrent.Volatile

class ServerClock(
    private val client: MaClient,
    session: MaSession,
    scope: CoroutineScope,
    private val monotonicNow: () -> Double,
) {
    @Volatile private var offset = 0.0

    @Volatile var measured = false
        private set

    init {
        scope.launch {
            session.state.collectLatest { state -> if (state is SessionState.Ready) measure() else measured = false }
        }
    }

    fun now(): Double = monotonicNow() + offset

    private suspend fun measure() {
        var attempt = 0
        while (true) {
            val sent = monotonicNow()
            val serverTime = try {
                (client.call("time") as? JsonPrimitive)?.doubleOrNull
            } catch (_: MaException) {
                null
            } catch (_: NotConnectedException) {
                null
            }
            if (serverTime != null) {
                offset = serverTime - (sent + monotonicNow()) / 2
                measured = true
                return
            }
            delay(reconnectDelay(attempt++))
        }
    }
}
