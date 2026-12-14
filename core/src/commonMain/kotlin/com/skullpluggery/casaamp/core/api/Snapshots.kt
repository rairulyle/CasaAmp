package com.skullpluggery.casaamp.core.api

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

/* Events are subscribed to before the snapshot is requested and applied after it, in order, so an
   event that lands while the snapshot is in flight is not overwritten by it. Events buffered before
   an attempt are dropped: that attempt's snapshot already covers them. Runs until cancelled; the
   caller cancels it when the session leaves Ready, which drops every event still buffered. */
suspend fun MaClient.followSnapshot(
    command: String,
    onSnapshot: suspend (JsonElement?) -> Unit,
    onEvent: suspend (Incoming.Event) -> Unit,
) = coroutineScope {
    val events = Channel<Incoming.Event>(Channel.UNLIMITED)
    launch(start = CoroutineStart.UNDISPATCHED) { this@followSnapshot.events.collect(events::send) }
    var attempt = 0
    while (true) {
        while (events.tryReceive().isSuccess) Unit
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
    for (event in events) onEvent(event)
}
