package com.skullpluggery.casaamp.core.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet

private class Request<V>(val value: V, val count: Int)

/* The state a toggle reads lags its command, so while a command for a key is in flight the next
   toggle builds on the value last requested instead of sending the same value again. */
internal class InFlight<V> {
    private val requests = MutableStateFlow<Map<String, Request<V>>>(emptyMap())

    suspend fun send(key: String, current: V, next: (V) -> V, command: suspend (V) -> Unit) {
        val value = requests.updateAndGet { all ->
            val pending = all[key]
            all + (key to Request(next(pending?.value ?: current), (pending?.count ?: 0) + 1))
        }.getValue(key).value
        try {
            command(value)
        } finally {
            requests.update { all ->
                val pending = all[key] ?: return@update all
                if (pending.count <= 1) all - key else all + (key to Request(pending.value, pending.count - 1))
            }
        }
    }
}
