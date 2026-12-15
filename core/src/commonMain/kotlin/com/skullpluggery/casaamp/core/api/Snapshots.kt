package com.skullpluggery.casaamp.core.api

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.serialization.json.JsonElement

/* Events are subscribed to before the snapshot is requested and applied after it, in order, so an
   event that lands while the snapshot is in flight is not overwritten by it. Events and reload
   requests buffered before an attempt are dropped: that attempt's snapshot already covers them. A
   reload applies every event received before it, then refetches the same way. Runs until cancelled;
   the caller cancels it when the session leaves Ready, which drops every event still buffered. */
suspend fun MaClient.followSnapshot(
    command: String,
    onSnapshot: suspend (JsonElement?) -> Unit,
    onEvent: suspend (Incoming.Event) -> Unit,
    reloads: ReceiveChannel<Unit> = Channel(),
) = coroutineScope {
    val events = Channel<Incoming.Event>(Channel.UNLIMITED)
    launch(start = CoroutineStart.UNDISPATCHED) { this@followSnapshot.events.collect(events::send) }
    var attempt = 0
    while (true) {
        while (events.tryReceive().isSuccess) {}
        while (reloads.tryReceive().isSuccess) {}
        val reply = try {
            call(command)
        } catch (_: MaException) {
            delay(reconnectDelay(attempt++))
            continue
        } catch (_: NotConnectedException) {
            delay(reconnectDelay(attempt++))
            continue
        }
        onSnapshot(reply)
        break
    }
    while (true) {
        select {
            events.onReceive { onEvent(it) }
            reloads.onReceive { reload(command, onSnapshot) }
        }
    }
}

private suspend fun MaClient.reload(command: String, onSnapshot: suspend (JsonElement?) -> Unit) {
    val reply = try {
        call(command)
    } catch (_: MaException) {
        return
    } catch (_: NotConnectedException) {
        return
    }
    onSnapshot(reply)
}
