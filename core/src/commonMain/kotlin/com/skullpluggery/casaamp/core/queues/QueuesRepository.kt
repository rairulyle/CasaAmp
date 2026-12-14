package com.skullpluggery.casaamp.core.queues

import com.skullpluggery.casaamp.core.api.Incoming
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.ServerClock
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.model.PlayerQueue
import com.skullpluggery.casaamp.core.model.QueueItem
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.core.model.decodeList
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

class QueuesRepository(
    private val client: MaClient,
    session: MaSession,
    private val clock: ServerClock,
    scope: CoroutineScope,
) {
    private val _queues = MutableStateFlow<Map<String, PlayerQueue>>(emptyMap())
    val queues: StateFlow<Map<String, PlayerQueue>> = _queues.asStateFlow()

    private val _itemsChanged = MutableSharedFlow<String>(extraBufferCapacity = 64)
    val itemsChanged: SharedFlow<String> = _itemsChanged.asSharedFlow()

    init {
        scope.launch {
            session.state.collectLatest { state ->
                when (state) {
                    is SessionState.Ready -> follow()
                    is SessionState.SignedOut -> _queues.value = emptyMap()
                    is SessionState.Connecting -> Unit
                }
            }
        }
    }

    suspend fun items(queueId: String, offset: Int, limit: Int = 500): List<QueueItem> =
        decodeList(
            client.call(
                "player_queues/items",
                queueArgs(queueId) {
                    put("offset", offset)
                    put("limit", limit)
                },
            ),
        )

    suspend fun playPause(queueId: String) = command("play_pause", queueId)

    suspend fun next(queueId: String) = command("next", queueId)

    suspend fun previous(queueId: String) = command("previous", queueId)

    suspend fun skip(queueId: String, seconds: Int) = command("skip", queueId) { put("seconds", seconds) }

    suspend fun seek(queueId: String, position: Int) = command("seek", queueId) { put("position", position) }

    suspend fun playIndex(queueId: String, queueItemId: String) =
        command("play_index", queueId) { put("index", queueItemId) }

    suspend fun setShuffle(queueId: String, enabled: Boolean) =
        command("shuffle", queueId) { put("shuffle_enabled", enabled) }

    suspend fun setRepeat(queueId: String, mode: RepeatMode) =
        command("repeat", queueId) { put("repeat_mode", maJson.encodeToJsonElement(RepeatMode.serializer(), mode)) }

    suspend fun moveItem(queueId: String, queueItemId: String, shift: Int) =
        command("move_item", queueId) {
            put("queue_item_id", queueItemId)
            put("pos_shift", shift)
        }

    suspend fun deleteItem(queueId: String, queueItemId: String) =
        command("delete_item", queueId) { put("item_id_or_index", queueItemId) }

    suspend fun clear(queueId: String) = command("clear", queueId)

    suspend fun transfer(sourceQueueId: String, targetQueueId: String) {
        client.call(
            "player_queues/transfer",
            buildJsonObject {
                put("source_queue_id", sourceQueueId)
                put("target_queue_id", targetQueueId)
            },
        )
    }

    private suspend fun command(name: String, queueId: String, extra: JsonObjectBuilder.() -> Unit = {}) {
        client.call("player_queues/$name", queueArgs(queueId, extra))
    }

    private suspend fun follow() = coroutineScope {
        val events = Channel<Incoming.Event>(Channel.UNLIMITED)
        launch(start = CoroutineStart.UNDISPATCHED) { client.events.collect(events::send) }
        load()?.let { snapshot -> _queues.value = snapshot.associateBy { it.queueId } }
        for (event in events) apply(event)
    }

    private suspend fun load(): List<PlayerQueue>? = try {
        decodeList<PlayerQueue>(client.call("player_queues/all"))
    } catch (_: MaException) {
        null
    } catch (_: NotConnectedException) {
        null
    }

    private fun apply(event: Incoming.Event) {
        when (event.event) {
            "queue_added", "queue_updated" -> decodeQueue(event.data)?.let(::put)
            "queue_items_updated" -> decodeQueue(event.data)?.let { queue ->
                put(queue)
                _itemsChanged.tryEmit(queue.queueId)
            }
            "queue_time_updated" -> {
                val queueId = event.objectId ?: return
                val elapsed = (event.data as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull ?: return
                val stamp = clock.now()
                _queues.update { queues ->
                    val queue = queues[queueId] ?: return@update queues
                    queues + (queueId to queue.copy(elapsedTime = elapsed, elapsedTimeLastUpdated = stamp))
                }
            }
        }
    }

    private fun put(queue: PlayerQueue) = _queues.update { it + (queue.queueId to queue) }

    private fun decodeQueue(data: JsonElement?): PlayerQueue? =
        runCatching { maJson.decodeFromJsonElement(PlayerQueue.serializer(), data as JsonObject) }.getOrNull()

    private fun queueArgs(queueId: String, extra: JsonObjectBuilder.() -> Unit = {}) =
        buildJsonObject {
            put("queue_id", queueId)
            extra()
        }
}
